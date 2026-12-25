package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.waygo.support.Issue5IntegrationSupport;
import java.net.http.WebSocketHandshakeException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class ConversationSyncIT extends Issue5IntegrationSupport {
  @Test
  void cursorsBindReaderDirectionAndConversationListOrdering() throws Exception {
    try (var owner = user();
        var a = user();
        var b = user()) {
      var trip = publish(owner, 3);
      String first = consult(a, trip);
      String second = consult(b, trip);
      // Creation and sends otherwise share the same frozen millisecond; make ordering explicit.
      advanceTo(clock.instant().plusMillis(1));
      try (var wire = a.socket()) {
        assertAck(wire.message(first, "recent one"));
        assertAck(wire.message(first, "recent two"));
      }
      var list = owner.get("/conversations?limit=1").expect(200);
      assertThat(items(list).getFirst().path("conversationId").asText()).isEqualTo(first);
      String listCursor = list.required("nextCursor").asText();
      var tail = owner.get("/conversations?limit=1&cursor=" + listCursor).expect(200);
      assertThat(items(tail).getFirst().path("conversationId").asText()).isEqualTo(second);
      a.get("/conversations?limit=1&cursor=" + listCursor).error(400, "VALIDATION_FAILED");
      String path = "/conversations/" + first + "/messages";
      var page = owner.get(path + "?afterSeq=0&limit=1").expect(200);
      String cursor = page.required("nextCursor").asText();
      a.get(path + "?afterSeq=0&limit=1&cursor=" + cursor).error(400, "VALIDATION_FAILED");
      owner.get(path + "?beforeSeq=2&limit=1&cursor=" + cursor).error(400, "VALIDATION_FAILED");
      owner.get(path + "?afterSeq=1&limit=1&cursor=" + cursor).error(400, "VALIDATION_FAILED");
    }
  }

  private static void assertAck(JsonNode frame) {
    assertThat(frame.path("type").asText()).isEqualTo("message.ack");
  }

  @Test
  void committedRetryAtExhaustedAllowanceDoesNotConsumeAgain() throws Exception {
    try (var owner = user();
        var a = user()) {
      String conversation = consult(a, publish(owner, 2));
      try (var wire = a.socket()) {
        var original = wire.message(conversation, "stable-first", "first");
        assertAck(original);
        for (int i = 1; i < 5; i++)
          assertAck(wire.message(conversation, "new-" + i, "message " + i));
        var replay = wire.message(conversation, "stable-first", "first");
        assertAck(replay);
        assertThat(replay.path("messageId").asText())
            .isEqualTo(original.path("messageId").asText());
        assertThat(history(owner, conversation)).hasSize(5);
        assertThat(summary(a, conversation).path("remainingDirectMessages").asInt()).isZero();
      }
    }
  }

  @Test
  void readPositionAndPagingBoundariesAreNotLimitedToOneHundredMessages() throws Exception {
    try (var owner = user();
        var a = user()) {
      String conversation = consult(a, publish(owner, 2));
      mutual(owner, a);
      String last = null;
      try (var wire = a.socket()) {
        for (int i = 0; i < 105; i++)
          last = wire.message(conversation, "many " + i).required("seq").asText();
      }
      String path = "/conversations/" + conversation;
      assertThat(items(owner.get(path + "/messages").expect(200))).hasSize(20);
      for (int limit : List.of(0, -1, 101))
        owner.get(path + "/messages?limit=" + limit).error(400, "VALIDATION_FAILED");
      owner.get(path + "/messages?cursor=invalid").error(400, "VALIDATION_FAILED");
      assertThat(
              owner
                  .write("PUT", path + "/read", Map.of("readSeq", last))
                  .expect(200)
                  .path("unreadCount")
                  .asInt())
          .isZero();
      assertThat(
              owner
                  .write("PUT", path + "/read", Map.of("readSeq", "1"))
                  .expect(200)
                  .path("readSeq")
                  .asText())
          .isEqualTo(last);
    }
  }

  @Test
  void messageRetriesAreUniqueConcurrentSafeAndReauthorized() throws Exception {
    try (var owner = user();
        var a = user();
        var outsider = user()) {
      String conversation = consult(a, publish(owner, 2));
      try (var one = a.socket();
          var two = a.socket();
          var intruder = outsider.socket()) {
        String clientId = UUID.randomUUID().toString();
        var results =
            race(
                () -> one.message(conversation, clientId, "只保存一次"),
                () -> two.message(conversation, clientId, "只保存一次"));
        for (JsonNode result : results)
          assertThat(result.path("type").asText()).isEqualTo("message.ack");
        assertThat(results.getFirst().path("messageId").asText())
            .isEqualTo(results.getLast().path("messageId").asText());
        assertThat(results.getFirst().path("seq").asText())
            .isEqualTo(results.getLast().path("seq").asText());
        assertThat(one.message(conversation, clientId, "修改内容").path("code").asText())
            .isEqualTo("IDEMPOTENCY_CONFLICT");
        assertThat(history(owner, conversation)).hasSize(1);
        assertThat(summary(a, conversation).path("remainingDirectMessages").asInt()).isEqualTo(4);
        assertThat(intruder.message(conversation, clientId, "只保存一次").path("code").asText())
            .isEqualTo("NOT_FOUND");
        outsider.get("/conversations/" + conversation + "/messages").error(404, "NOT_FOUND");
        outsider
            .write(
                "PUT",
                "/conversations/" + conversation + "/read",
                Map.of("readSeq", results.getFirst().path("seq").asText()))
            .error(404, "NOT_FOUND");
        assertThat(items(outsider.get("/conversations").expect(200))).isEmpty();
      }
    }
  }

  @Test
  void acknowledgementRequiresCommitAndFailureDoesNotConsumeAllowance() throws Exception {
    try (var owner = user();
        var a = user()) {
      String conversation = consult(a, publish(owner, 2));
      String clientId = UUID.randomUUID().toString();
      try (var wire = a.socket()) {
        jdbc.execute(
            "CREATE TRIGGER issue5_fail_message BEFORE INSERT ON chat_message FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected message failure'");
        try {
          assertThat(wire.message(conversation, clientId, "失败后重试").path("type").asText())
              .isEqualTo("error");
          assertThat(history(owner, conversation)).isEmpty();
          assertThat(summary(a, conversation).path("remainingDirectMessages").asInt()).isEqualTo(5);
        } finally {
          jdbc.execute("DROP TRIGGER issue5_fail_message");
        }
        JsonNode ack = wire.message(conversation, clientId, "失败后重试");
        assertThat(ack.path("type").asText()).isEqualTo("message.ack");
        // A separate HTTP connection must observe the message immediately after ack.
        assertThat(history(owner, conversation))
            .singleElement()
            .satisfies(
                message -> {
                  assertThat(message.path("messageId").asText())
                      .isEqualTo(ack.path("messageId").asText());
                  assertThat(message.path("text").asText()).isEqualTo("失败后重试");
                });
        assertThat(
                jdbc.queryForObject(
                    "select count(*) from chat_message where conversation_id=? and sender_id=? and client_message_id=?",
                    Long.class,
                    conversation,
                    a.id,
                    clientId))
            .isEqualTo(1);
      }
    }
  }

  @Test
  void pagesReconnectAndReadPositionsUsePersistedVisibleSequence() throws Exception {
    try (var owner = user();
        var a = user()) {
      String conversation = consult(a, publish(owner, 2));
      mutual(owner, a);
      var sent = new ArrayList<String>();
      try (var wire = a.socket()) {
        for (int i = 0; i < 7; i++)
          sent.add(wire.message(conversation, "历史 " + i).required("seq").asText());
      }
      assertThat(summary(owner, conversation).path("unreadCount").asInt()).isEqualTo(7);
      assertThat(summary(a, conversation).path("unreadCount").asInt()).isZero();
      assertThat(summary(owner, conversation).path("lastVisibleMessage").path("text").asText())
          .isEqualTo("历史 6");
      String path = "/conversations/" + conversation;
      JsonNode latest = owner.get(path + "/messages?limit=3").expect(200);
      assertThat(items(latest).stream().map(item -> item.path("seq").asText()))
          .containsExactlyElementsOf(sent.subList(4, 7));
      var previous =
          owner
              .get(
                  path
                      + "/messages?limit=3&beforeSeq="
                      + sent.get(4)
                      + "&cursor="
                      + latest.required("nextCursor").asText())
              .expect(200);
      assertThat(items(previous).stream().map(item -> item.path("seq").asText()))
          .containsExactlyElementsOf(sent.subList(1, 4));
      var recovered = new ArrayList<String>();
      String cursor = null;
      do {
        JsonNode page =
            owner
                .get(
                    path
                        + "/messages?limit=2&afterSeq="
                        + sent.get(2)
                        + (cursor == null ? "" : "&cursor=" + cursor))
                .expect(200);
        items(page).forEach(item -> recovered.add(item.path("seq").asText()));
        cursor = page.path("nextCursor").isNull() ? null : page.path("nextCursor").asText();
      } while (cursor != null && recovered.size() <= 7);
      assertThat(recovered).containsExactlyElementsOf(sent.subList(3, 7)).doesNotHaveDuplicates();
      owner.get(path + "/messages?beforeSeq=3&afterSeq=2").error(400, "VALIDATION_FAILED");
      owner.write("PUT", path + "/read", Map.of("readSeq", sent.getLast())).expect(200);
      assertThat(
              owner
                  .write("PUT", path + "/read", Map.of("readSeq", sent.getFirst()))
                  .expect(200)
                  .path("readSeq")
                  .asText())
          .isEqualTo(sent.getLast());
      owner
          .write("PUT", path + "/read", Map.of("readSeq", "9223372036854775806"))
          .error(400, "VALIDATION_FAILED");
      assertThat(summary(owner, conversation).path("unreadCount").asInt()).isZero();
      try (var recipient = owner.socket();
          var sender = a.socket()) {
        JsonNode ack = sender.message(conversation, "重连后消息");
        recipient.take(frame -> frame.path("type").asText().equals("conversation.changed"));
        var page = owner.get(path + "/messages?afterSeq=" + sent.getLast()).expect(200);
        assertThat(items(page))
            .singleElement()
            .satisfies(
                message ->
                    assertThat(message.path("messageId").asText())
                        .isEqualTo(ack.path("messageId").asText()));
      }
    }
  }

  @Test
  void websocketRequiresAuthenticatedOriginAndCsrfInitialization() throws Exception {
    try (var a = user()) {
      assertThatThrownBy(() -> a.rawSocket("https://untrusted.invalid"))
          .isInstanceOf(ExecutionException.class)
          .cause()
          .isInstanceOf(WebSocketHandshakeException.class)
          .satisfies(
              error ->
                  assertThat(((WebSocketHandshakeException) error).getResponse().statusCode())
                      .isEqualTo(403));
      try (var guest = new Session()) {
        assertThatThrownBy(() -> guest.rawSocket(ORIGIN))
            .isInstanceOf(ExecutionException.class)
            .cause()
            .isInstanceOf(WebSocketHandshakeException.class)
            .satisfies(
                error ->
                    assertThat(((WebSocketHandshakeException) error).getResponse().statusCode())
                        .isEqualTo(401));
      }
      try (var wire = a.rawSocket(ORIGIN)) {
        wire.send(Map.of("type", "session.init", "csrfToken", "invalid"));
        assertThat(wire.closed.get(10, TimeUnit.SECONDS)).isEqualTo(1008);
      }
      try (var wire = a.rawSocket(ORIGIN)) {
        wire.send(
            Map.of(
                "type",
                "message.send",
                "requestId",
                "uninitialized",
                "conversationId",
                "1",
                "clientMessageId",
                "one",
                "text",
                "不允许"));
        assertThat(wire.closed.get(10, TimeUnit.SECONDS)).isEqualTo(1008);
      }
    }
  }

  @Test
  void textAndClientIdentifierBoundariesRejectWithoutPersisting() throws Exception {
    try (var owner = user();
        var a = user()) {
      String conversation = consult(a, publish(owner, 2));
      try (var wire = a.socket()) {
        for (String text : List.of("", "x".repeat(2001)))
          assertThat(wire.message(conversation, text).path("code").asText())
              .isEqualTo("VALIDATION_FAILED");
        for (String id : List.of("", "x".repeat(65), "界".repeat(22)))
          assertThat(wire.message(conversation, id, "合法文字").path("code").asText())
              .isEqualTo("VALIDATION_FAILED");
        assertThat(history(owner, conversation)).isEmpty();
        assertThat(
                wire.message(conversation, "x".repeat(64), "x".repeat(2000)).path("type").asText())
            .isEqualTo("message.ack");
      }
    }
  }
}
