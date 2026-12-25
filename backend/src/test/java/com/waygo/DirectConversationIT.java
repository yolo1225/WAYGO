package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;

import com.waygo.support.Issue5IntegrationSupport;
import org.junit.jupiter.api.Test;

class DirectConversationIT extends Issue5IntegrationSupport {
  @Test
  void followIsIdempotentAndStrangerEntryRequiresAVisibleTrip() throws Exception {
    try (var a = user();
        var b = user()) {
      a.write("PUT", "/me/follows/" + a.id, null).error(400, "VALIDATION_FAILED");
      a.write("DELETE", "/me/follows/" + a.id, null).error(400, "VALIDATION_FAILED");
      a.write("POST", "/users/" + b.id + "/conversation", null).error(403, "FORBIDDEN");
      a.write("POST", "/trips/9223372036854775806/consultation", null).error(404, "NOT_FOUND");
      for (int i = 0; i < 2; i++) a.write("PUT", "/me/follows/" + b.id, null).expect(204);
      a.write("POST", "/users/" + b.id + "/conversation", null).error(403, "FORBIDDEN");
      b.write("PUT", "/me/follows/" + a.id, null).expect(204);
      String conversation =
          a.write("POST", "/users/" + b.id + "/conversation", null)
              .expect(200)
              .path("conversationId")
              .asText();
      assertThat(
              b.write("POST", "/users/" + a.id + "/conversation", null)
                  .expect(200)
                  .path("conversationId")
                  .asText())
          .isEqualTo(conversation);
      assertThat(summary(a, conversation).path("remainingDirectMessages").isNull()).isTrue();
      for (int i = 0; i < 2; i++) a.write("DELETE", "/me/follows/" + b.id, null).expect(204);
      assertThat(summary(a, conversation).path("remainingDirectMessages").asInt()).isEqualTo(5);
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from user_follow where actor_id=? and target_id=?",
                  Long.class,
                  a.id,
                  b.id))
          .isZero();
    }
  }

  @Test
  void pairAllowanceSurvivesTripChangesMutualPeriodAndConfirmation() throws Exception {
    try (var owner = user();
        var a = user()) {
      var first = publish(owner, 2);
      String conversation = consult(a, first);
      try (var sender = a.socket();
          var receiver = owner.socket()) {
        for (int i = 0; i < 4; i++) assertAck(sender.message(conversation, "陌生咨询 " + i));
        assertThat(summary(a, conversation).path("remainingDirectMessages").asInt()).isEqualTo(1);
        assertThat(summary(owner, conversation).path("remainingDirectMessages").asInt())
            .isEqualTo(5);
        assertThat(consult(a, publish(owner, 2))).isEqualTo(conversation);
        join(owner, a, first);
        assertThat(summary(a, conversation).path("remainingDirectMessages").asInt()).isEqualTo(1);
        mutual(a, owner);
        for (int i = 0; i < 7; i++) assertAck(sender.message(conversation, "互关期间 " + i));
        assertThat(summary(a, conversation).path("remainingDirectMessages").isNull()).isTrue();
        a.write("DELETE", "/me/follows/" + owner.id, null).expect(204);
        assertThat(summary(a, conversation).path("remainingDirectMessages").asInt()).isEqualTo(1);
        assertAck(sender.message(conversation, "最后一个额度"));
        assertThat(sender.message(conversation, "不能发送").path("code").asText())
            .isEqualTo("DM_LIMIT_REACHED");
        assertAck(receiver.message(conversation, "另一方仍有独立额度"));
        assertThat(summary(owner, conversation).path("remainingDirectMessages").asInt())
            .isEqualTo(4);
        assertThat(summary(a, conversation).path("canSend").asBoolean()).isFalse();
      }
    }
  }

  @Test
  void concurrentConsultationReusesOneConversationAndLastAllowanceIsAtomic() throws Exception {
    try (var owner = user();
        var a = user()) {
      var trip = publish(owner, 2);
      var conversations = race(() -> consult(a, trip), () -> consult(a, trip));
      assertThat(conversations.getFirst()).isEqualTo(conversations.getLast());
      String conversation = conversations.getFirst();
      try (var one = a.socket();
          var two = a.socket()) {
        for (int i = 0; i < 4; i++) assertAck(one.message(conversation, "额度 " + i));
        var results =
            race(() -> one.message(conversation, "竞争 A"), () -> two.message(conversation, "竞争 B"));
        assertThat(results.stream().map(item -> item.path("type").asText()))
            .containsExactlyInAnyOrder("message.ack", "error");
        assertThat(
                results.stream()
                    .filter(item -> item.path("type").asText().equals("error"))
                    .map(item -> item.path("code").asText()))
            .containsExactly("DM_LIMIT_REACHED");
        assertThat(history(a, conversation)).hasSize(5);
        assertThat(summary(a, conversation).path("remainingDirectMessages").asInt()).isZero();
      }
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from conversation where id=?", Long.class, conversation))
          .isEqualTo(1);
    }
  }

  private static void assertAck(tools.jackson.databind.JsonNode frame) {
    assertThat(frame.path("type").asText()).isEqualTo("message.ack");
  }
}
