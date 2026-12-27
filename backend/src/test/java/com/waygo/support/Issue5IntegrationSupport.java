package com.waygo.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.waygo.WaygoApplication;
import com.waygo.support.Issue5TestConfiguration.MutableClock;
import com.waygo.trip.service.TripExpiryService;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.MySQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Real HTTP/WebSocket seam. SQL is reserved for persistence checks and failure injection. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public abstract class Issue5IntegrationSupport {
  protected static final ObjectMapper JSON = new ObjectMapper();
  protected static final String ORIGIN = "http://127.0.0.1:41739";
  protected ConfigurableApplicationContext app;
  protected JdbcTemplate jdbc;
  protected MutableClock clock;
  private MySQLContainer<?> database;
  private String base;
  private int tripSlot;

  @BeforeAll
  void startIssue5Application() {
    database = new MySQLContainer<>("mysql:8.4").withCommand("--log-bin-trust-function-creators=1");
    try {
      database.start();
      app =
          new SpringApplicationBuilder(WaygoApplication.class, Issue5TestConfiguration.class)
              .profiles("integration", "issue5-test")
              .run(
                  "--server.port=0",
                  "--waygo.storage.provider=local",
                  "--waygo.avatar-upload-enabled=true",
                  "--server.address=127.0.0.1",
                  "--spring.datasource.url="
                      + database.getJdbcUrl()
                      + (database.getJdbcUrl().contains("?") ? "&" : "?")
                      + "serverTimezone=UTC",
                  "--spring.datasource.username=" + database.getUsername(),
                  "--spring.datasource.password=" + database.getPassword(),
                  "--waygo.token-encryption-key="
                      + java.util.Base64.getEncoder().encodeToString(new byte[32]),
                  "--waygo.contact-encryption-key="
                      + java.util.Base64.getEncoder().encodeToString(new byte[32]),
                  "--waygo.cookie-secure=false",
                  "--server.servlet.session.cookie.secure=false",
                  "--waygo.public-url=" + ORIGIN,
                  "--management.health.mail.enabled=false");
      base = "http://127.0.0.1:" + app.getBean(Environment.class).getProperty("local.server.port");
      jdbc = app.getBean(JdbcTemplate.class);
      clock = app.getBean(MutableClock.class);
    } catch (RuntimeException | Error failure) {
      stopIssue5Application();
      throw failure;
    }
  }

  @AfterAll
  void stopIssue5Application() {
    if (app != null) app.close();
    if (database != null) database.close();
  }

  protected Session user() throws Exception {
    var session = new Session();
    String email = "issue5-" + UUID.randomUUID() + "@example.com";
    var credentials = Map.of("email", email, "password", "WaygoFixture123");
    session.write("POST", "/auth/register", credentials).expect(202);
    session.id =
        session.write("POST", "/auth/login", credentials).expect(200).path("userId").asText();
    session.write("PATCH", "/me/profile", Map.of("nickname", "Issue5 " + session.id)).expect(200);
    return session;
  }

  protected Trip publish(Session owner, int companions) throws Exception {
    Instant start =
        clock
            .instant()
            .plus(3, ChronoUnit.DAYS)
            .plus(2L * tripSlot++, ChronoUnit.HOURS)
            .truncatedTo(ChronoUnit.SECONDS);
    Instant end = start.plus(30, ChronoUnit.MINUTES);
    JsonNode result =
        owner
            .write(
                "POST",
                "/trips",
                Map.of(
                    "origin", Map.of("text", "Issue5 校南门"),
                    "destination", Map.of("text", "Issue5 高铁站"),
                    "timeMode", "WINDOW",
                    "departureStart", start.toString(),
                    "departureEnd", end.toString(),
                    "travelMode", "TAXI",
                    "desiredCompanions", companions))
            .expect(201);
    return new Trip(result.required("tripId").asText(), end);
  }

  protected String apply(Session member, Trip trip) throws Exception {
    return member
        .write("POST", "/trips/" + trip.id() + "/applications", Map.of())
        .expect(201)
        .required("applicationId")
        .asText();
  }

  protected JsonNode accept(Session owner, String application) throws Exception {
    return owner.write("POST", "/applications/" + application + "/accept", null).expect(200);
  }

  protected JsonNode join(Session owner, Session member, Trip trip) throws Exception {
    return accept(owner, apply(member, trip));
  }

  protected void leave(Session member, String participation) throws Exception {
    member
        .write("POST", "/participations/" + participation + "/leave", Map.of("confirmed", true))
        .expect(200);
  }

  protected String consult(Session member, Trip trip) throws Exception {
    return member
        .write("POST", "/trips/" + trip.id() + "/consultation", null)
        .expect(200)
        .required("conversationId")
        .asText();
  }

  protected void mutual(Session a, Session b) throws Exception {
    a.write("PUT", "/me/follows/" + b.id, null).expect(204);
    b.write("PUT", "/me/follows/" + a.id, null).expect(204);
  }

  protected JsonNode summary(Session session, String conversation) throws Exception {
    for (JsonNode item : items(session.get("/conversations").expect(200)))
      if (item.path("conversationId").asText().equals(conversation)) return item;
    throw new AssertionError("Conversation missing from visible list: " + conversation);
  }

  protected List<JsonNode> history(Session session, String conversation) throws Exception {
    return items(session.get("/conversations/" + conversation + "/messages?limit=100").expect(200));
  }

  protected static List<JsonNode> items(JsonNode page) {
    var result = new ArrayList<JsonNode>();
    page.required("items").forEach(result::add);
    return result;
  }

  protected void advanceTo(Instant now) {
    clock.advanceTo(now);
    app.getBean(TripExpiryService.class).expireDueTrips(now, 1000);
  }

  protected static <T> List<T> race(ThrowingSupplier<T> first, ThrowingSupplier<T> second)
      throws Exception {
    var barrier = new CyclicBarrier(2);
    try (var executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
      var a =
          executor.submit(
              () -> {
                barrier.await(10, TimeUnit.SECONDS);
                return first.get();
              });
      var b =
          executor.submit(
              () -> {
                barrier.await(10, TimeUnit.SECONDS);
                return second.get();
              });
      return List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS));
    }
  }

  @FunctionalInterface
  protected interface ThrowingSupplier<T> {
    T get() throws Exception;
  }

  protected record Trip(String id, Instant end) {}

  protected record Reply(int status, JsonNode body, Map<String, List<String>> headers) {
    public JsonNode expect(int expected) {
      assertThat(status).as("HTTP response: %s", body).isEqualTo(expected);
      return body;
    }

    public void error(int expected, String code) {
      assertThat(expect(expected).path("code").asText()).isEqualTo(code);
    }

    public String header(String name) {
      return headers.entrySet().stream()
          .filter(entry -> entry.getKey().equalsIgnoreCase(name))
          .flatMap(entry -> entry.getValue().stream())
          .findFirst()
          .orElse("");
    }
  }

  protected final class Session implements AutoCloseable {
    public Session() {}

    public String id;
    private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    private final HttpClient http =
        HttpClient.newBuilder()
            .cookieHandler(cookies)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public Reply get(String path) throws Exception {
      return request("GET", path, null, null);
    }

    public Reply write(String method, String path, Object body) throws Exception {
      return write(method, path, body, UUID.randomUUID().toString());
    }

    public Reply write(String method, String path, Object body, String key) throws Exception {
      String csrf = get("/auth/csrf").expect(200).required("token").asText();
      return request(method, path, body, csrf, key);
    }

    private Reply request(String method, String path, Object body, String csrf) throws Exception {
      return request(method, path, body, csrf, UUID.randomUUID().toString());
    }

    private Reply request(String method, String path, Object body, String csrf, String key)
        throws Exception {
      var request =
          HttpRequest.newBuilder(URI.create(base + "/api/v1" + path))
              .timeout(Duration.ofSeconds(15))
              .header("Origin", ORIGIN)
              .header("Content-Type", "application/json");
      if (csrf != null) request.header("X-CSRF-Token", csrf).header("Idempotency-Key", key);
      var response =
          http.send(
              request
                  .method(
                      method,
                      body == null
                          ? HttpRequest.BodyPublishers.noBody()
                          : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)))
                  .build(),
              HttpResponse.BodyHandlers.ofString());
      return new Reply(
          response.statusCode(),
          response.body().isBlank() ? JSON.nullNode() : JSON.readTree(response.body()),
          response.headers().map());
    }

    public Wire socket() throws Exception {
      var wire = rawSocket(ORIGIN);
      wire.send(
          Map.of(
              "type",
              "session.init",
              "csrfToken",
              get("/auth/csrf").expect(200).path("token").asText()));
      wire.take(frame -> frame.path("type").asText().equals("session.ready"));
      return wire;
    }

    public Wire rawSocket(String origin) throws Exception {
      var wire = new Wire();
      wire.socket =
          http.newWebSocketBuilder()
              .header("Origin", origin)
              .connectTimeout(Duration.ofSeconds(10))
              .buildAsync(URI.create(base.replaceFirst("http", "ws") + "/ws/v1"), wire)
              .get(10, TimeUnit.SECONDS);
      return wire;
    }

    @Override
    public void close() {
      http.close();
    }
  }

  protected static final class Wire implements WebSocket.Listener, AutoCloseable {
    private final BlockingQueue<JsonNode> frames = new LinkedBlockingQueue<>();
    private final List<JsonNode> deferred = new ArrayList<>();
    private final StringBuilder text = new StringBuilder();
    public final CompletableFuture<Integer> closed = new CompletableFuture<>();
    private WebSocket socket;

    @Override
    public void onOpen(WebSocket socket) {
      socket.request(1);
    }

    @Override
    public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
      text.append(data);
      if (last) {
        frames.add(JSON.readTree(text.toString()));
        text.setLength(0);
      }
      socket.request(1);
      return null;
    }

    @Override
    public CompletionStage<?> onClose(WebSocket socket, int code, String reason) {
      closed.complete(code);
      return null;
    }

    @Override
    public void onError(WebSocket socket, Throwable failure) {
      closed.completeExceptionally(failure);
    }

    public void send(Object frame) throws Exception {
      socket.sendText(JSON.writeValueAsString(frame), true).get(10, TimeUnit.SECONDS);
    }

    public JsonNode message(String conversation, String clientId, String text) throws Exception {
      String request = UUID.randomUUID().toString();
      send(
          Map.of(
              "type",
              "message.send",
              "requestId",
              request,
              "conversationId",
              conversation,
              "clientMessageId",
              clientId,
              "text",
              text));
      return take(frame -> frame.path("requestId").asText().equals(request));
    }

    public JsonNode message(String conversation, String text) throws Exception {
      return message(conversation, UUID.randomUUID().toString(), text);
    }

    public JsonNode take(Predicate<JsonNode> matches) throws Exception {
      for (int i = 0; i < deferred.size(); i++)
        if (matches.test(deferred.get(i))) return deferred.remove(i);
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
      while (true) {
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0)
          throw new AssertionError("Expected WebSocket frame missing: " + deferred);
        JsonNode frame = frames.poll(remaining, TimeUnit.NANOSECONDS);
        if (frame == null)
          throw new AssertionError("WebSocket frame timeout; buffered: " + deferred);
        if (matches.test(frame)) return frame;
        deferred.add(frame);
      }
    }

    @Override
    public void close() {
      socket.abort();
    }
  }
}
