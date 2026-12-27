package com.waygo.support;

import com.sun.net.httpserver.HttpServer;
import com.waygo.WaygoApplication;
import com.waygo.support.Issue5TestConfiguration.MutableClock;
import com.waygo.trip.service.TripExpiryService;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.testcontainers.containers.MySQLContainer;
import tools.jackson.databind.ObjectMapper;

/** Run with the test classpath. Never included in the production jar. */
public final class Issue5TestApplication {
  private Issue5TestApplication() {}

  public static void main(String[] args) throws Exception {
    String token = System.getenv("WAYGO_ISSUE5_CONTROL_TOKEN");
    if (token == null || token.length() < 24)
      throw new IllegalArgumentException(
          "Set WAYGO_ISSUE5_CONTROL_TOKEN to at least 24 characters");
    int port = Integer.parseInt(System.getenv().getOrDefault("WAYGO_ISSUE5_CONTROL_PORT", "18085"));
    var control = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
    var database =
        new MySQLContainer<>("mysql:8.4").withCommand("--log-bin-trust-function-creators=1");
    org.springframework.context.ConfigurableApplicationContext app;
    try {
      database.start();
      var launchArgs = new ArrayList<>(Arrays.asList(args));
      launchArgs.addAll(
          List.of(
              "--spring.datasource.url="
                  + database.getJdbcUrl()
                  + (database.getJdbcUrl().contains("?") ? "&" : "?")
                  + "serverTimezone=UTC",
              "--spring.datasource.username=" + database.getUsername(),
              "--spring.datasource.password=" + database.getPassword(),
              "--waygo.storage.provider=local",
              "--waygo.avatar-upload-enabled=true",
              "--waygo.cookie-secure=false",
              "--server.servlet.session.cookie.secure=false",
              "--management.health.mail.enabled=false"));
      app =
          new SpringApplicationBuilder(WaygoApplication.class, Issue5TestConfiguration.class)
              .profiles("issue5-test")
              .run(launchArgs.toArray(String[]::new));
    } catch (RuntimeException | Error failure) {
      control.stop(0);
      database.close();
      throw failure;
    }
    var clock = app.getBean(MutableClock.class);
    var json = new ObjectMapper();
    // Fixture-only role setup, available exclusively in this token-protected loopback test
    // launcher.
    control.createContext(
        "/report-permissions",
        exchange -> {
          try (exchange) {
            if (!token.equals(exchange.getRequestHeaders().getFirst("X-Issue5-Control-Token"))) {
              exchange.sendResponseHeaders(403, -1);
              return;
            }
            if (!exchange.getRequestURI().getPath().equals("/report-permissions")) {
              exchange.sendResponseHeaders(404, -1);
              return;
            }
            if (!exchange.getRequestMethod().equals("POST")) {
              exchange.sendResponseHeaders(405, -1);
              return;
            }
            try {
              var input = json.readTree(exchange.getRequestBody());
              long user = Long.parseLong(input.required("userId").asText());
              var requested = input.required("permissions");
              if (input.has("operator") && !input.path("operator").isBoolean())
                throw new IllegalArgumentException();
              if (user < 1 || !requested.isArray()) throw new IllegalArgumentException();
              var codes = new java.util.HashSet<String>();
              for (var item : requested) {
                if (!item.isString()
                    || !java.util.Set.of(
                            "REPORT_QUEUE_READ",
                            "REPORT_ASSIGN",
                            "REPORT_HANDLE",
                            "USER_MANAGE",
                            "TRIP_MANAGE",
                            "PLACE_MANAGE")
                        .contains(item.asText())) throw new IllegalArgumentException();
                codes.add(item.asText());
              }
              var jdbc = app.getBean(org.springframework.jdbc.core.JdbcTemplate.class);
              new org.springframework.transaction.support.TransactionTemplate(
                      app.getBean(org.springframework.transaction.PlatformTransactionManager.class))
                  .executeWithoutResult(
                      status -> {
                        if (jdbc.queryForObject(
                                "SELECT COUNT(*) FROM user_account WHERE id=? AND status=1",
                                Integer.class,
                                user)
                            != 1) throw new IllegalArgumentException();
                        if (input.has("operator")) {
                          if (input.path("operator").asBoolean())
                            jdbc.update(
                                "INSERT IGNORE INTO user_role(user_id,role_id) SELECT ?,id FROM role WHERE code='operator'",
                                user);
                          else
                            jdbc.update(
                                "DELETE ur FROM user_role ur JOIN role r ON r.id=ur.role_id WHERE ur.user_id=? AND r.code='operator'",
                                user);
                        }
                        String role = "verify-report-" + user;
                        jdbc.update(
                            "INSERT INTO role(code) VALUES(?) ON DUPLICATE KEY UPDATE code=VALUES(code)",
                            role);
                        Long roleId =
                            jdbc.queryForObject(
                                "SELECT id FROM role WHERE code=?", Long.class, role);
                        jdbc.update(
                            "INSERT IGNORE INTO user_role(user_id,role_id) VALUES(?,?)",
                            user,
                            roleId);
                        jdbc.update("DELETE FROM role_permission WHERE role_id=?", roleId);
                        for (String code : codes)
                          jdbc.update(
                              "INSERT INTO role_permission(role_id,permission_id) SELECT ?,id FROM permission WHERE code=?",
                              roleId,
                              code);
                      });
              exchange.sendResponseHeaders(204, -1);
            } catch (IllegalArgumentException error) {
              exchange.sendResponseHeaders(400, -1);
            } catch (Exception error) {
              exchange.sendResponseHeaders(500, -1);
            }
          }
        });
    control.createContext(
        "/clock",
        exchange -> {
          try (exchange) {
            if (!token.equals(exchange.getRequestHeaders().getFirst("X-Issue5-Control-Token"))) {
              exchange.sendResponseHeaders(403, -1);
              return;
            }
            int status = 200;
            Map<String, Object> result;
            try {
              if (!exchange.getRequestURI().getPath().equals("/clock")) {
                exchange.sendResponseHeaders(404, -1);
                return;
              }
              if (exchange.getRequestMethod().equals("POST")) {
                var input = json.readTree(exchange.getRequestBody());
                clock.advanceTo(Instant.parse(input.required("instant").asText()));
                app.getBean(TripExpiryService.class).expireDueTrips(clock.instant(), 1000);
              } else if (!exchange.getRequestMethod().equals("GET")) {
                exchange.sendResponseHeaders(405, -1);
                return;
              }
              result = Map.of("instant", clock.instant().toString(), "environment", "issue5-test");
            } catch (IllegalArgumentException error) {
              status = 400;
              result = Map.of("error", "Invalid instant or time moved backwards");
            } catch (Exception error) {
              status = 500;
              result = Map.of("error", "Clock advance or trip expiry failed");
            }
            byte[] body = json.writeValueAsString(result).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
          }
        });
    Runtime.getRuntime()
        .addShutdownHook(
            new Thread(
                () -> {
                  control.stop(0);
                  app.close();
                  database.close();
                }));
    control.start();
    System.out.println("Issue 5 test clock ready on loopback port " + port);
  }
}
