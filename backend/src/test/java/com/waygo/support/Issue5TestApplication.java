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
