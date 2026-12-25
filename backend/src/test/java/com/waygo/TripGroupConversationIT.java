package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;

import com.waygo.support.Issue5IntegrationSupport;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class TripGroupConversationIT extends Issue5IntegrationSupport {
  @Test
  void failedGroupCreationRollsBackAcceptanceAndCanBeRetried() throws Exception {
    try (var owner = user();
        var a = user();
        var b = user()) {
      Trip trip = publish(owner, 2);
      join(owner, a, trip);
      String application = apply(b, trip);
      jdbc.execute(
          "CREATE TRIGGER issue5_fail_group BEFORE INSERT ON group_membership FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected group membership failure'");
      try {
        owner
            .write("POST", "/applications/" + application + "/accept", null)
            .error(500, "INTERNAL_ERROR");
      } finally {
        jdbc.execute("DROP TRIGGER issue5_fail_group");
      }
      assertThat(owner.get("/trips/" + trip.id()).expect(200).path("confirmedCount").asInt())
          .isEqualTo(1);
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from conversation where trip_id=?", Long.class, trip.id()))
          .isZero();
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from current_application where application_id=?",
                  Long.class,
                  application))
          .isEqualTo(1);
      String group = accept(owner, application).required("groupConversationId").asText();
      assertThat(items(owner.get("/conversations/" + group + "/members").expect(200))).hasSize(3);
    }
  }

  @Test
  void concurrentAcceptancesCreateOneGroupAndNewMembersSeeOnlyTheirPeriod() throws Exception {
    try (var owner = user();
        var a = user();
        var b = user();
        var c = user();
        var outsider = user()) {
      Trip trip = publish(owner, 4);
      JsonNode first = join(owner, a, trip);
      assertThat(first.path("groupConversationId").isNull()).isTrue();
      String applicationB = apply(b, trip);
      String applicationC = apply(c, trip);
      var accepted = race(() -> accept(owner, applicationB), () -> accept(owner, applicationC));
      String group = accepted.getFirst().required("groupConversationId").asText();
      assertThat(accepted.getLast().path("groupConversationId").asText()).isEqualTo(group);
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from conversation where trip_id=? and kind=2",
                  Long.class,
                  trip.id()))
          .isEqualTo(1);
      assertThat(owner.get("/trips/" + trip.id()).expect(200).path("groupConversationId").asText())
          .isEqualTo(group);
      for (Session member : List.of(owner, a, b, c)) {
        assertThat(summary(member, group).path("kind").asText()).isEqualTo("GROUP");
        assertThat(items(member.get("/conversations/" + group + "/members").expect(200)))
            .hasSize(4);
      }
      outsider.get("/conversations/" + group + "/messages").error(404, "NOT_FOUND");
      outsider.get("/conversations/" + group + "/members").error(404, "NOT_FOUND");
      String oldSeq;
      try (var wire = owner.socket()) {
        oldSeq = wire.message(group, "新成员加入前的秘密").required("seq").asText();
      }
      assertThat(join(owner, outsider, trip).path("groupConversationId").asText()).isEqualTo(group);
      try (var wire = owner.socket()) {
        wire.message(group, "新成员加入后的消息");
      }
      var visible = history(outsider, group);
      assertThat(visible.stream().map(item -> item.path("text").asText()))
          .contains("新成员加入后的消息")
          .doesNotContain("新成员加入前的秘密");
      assertThat(
              outsider
                  .get("/conversations/" + group + "/messages?beforeSeq=" + oldSeq)
                  .expect(200)
                  .path("items")
                  .isEmpty())
          .isTrue();
      outsider
          .write("PUT", "/conversations/" + group + "/read", Map.of("readSeq", oldSeq))
          .error(400, "VALIDATION_FAILED");
      assertThat(summary(outsider, group).path("lastVisibleMessage").path("text").asText())
          .isEqualTo("新成员加入后的消息");
      assertThat(visible.stream().filter(item -> item.path("kind").asText().equals("SYSTEM")))
          .isNotEmpty();
    }
  }

  @Test
  void leaveRevokesExistingSocketAndRejoinDoesNotRecoverOldHistoryOrReadPosition()
      throws Exception {
    try (var owner = user();
        var a = user();
        var b = user()) {
      Trip trip = publish(owner, 2);
      JsonNode acceptedA = join(owner, a, trip);
      String group = join(owner, b, trip).required("groupConversationId").asText();
      String direct = consult(a, trip);
      try (var wire = a.socket();
          var remaining = owner.socket()) {
        for (int i = 0; i < 5; i++) assertAck(wire.message(direct, "私信额度 " + i));
        assertAck(wire.message(group, "群聊不受私信额度影响"));
        String clientId = "old-period-message";
        JsonNode ack = wire.message(group, clientId, "旧资格消息");
        a.write(
                "PUT",
                "/conversations/" + group + "/read",
                Map.of("readSeq", ack.path("seq").asText()))
            .expect(200);
        leave(a, acceptedA.required("participationId").asText());
        a.get("/conversations/" + group + "/messages").error(404, "NOT_FOUND");
        a.get("/conversations/" + group + "/members").error(404, "NOT_FOUND");
        assertThat(
                items(a.get("/conversations").expect(200)).stream()
                    .map(item -> item.path("conversationId").asText()))
            .doesNotContain(group);
        assertThat(wire.message(group, clientId, "旧资格消息").path("code").asText())
            .isEqualTo("NOT_FOUND");
        assertThat(remaining.message(group, "人数不足不能发送").path("code").asText())
            .isEqualTo("GROUP_READ_ONLY");
        assertThat(history(owner, group).stream().map(item -> item.path("text").asText()))
            .contains("旧资格消息");
        JsonNode rejoined = join(owner, a, trip);
        assertThat(rejoined.path("participationId").asText())
            .isNotEqualTo(acceptedA.path("participationId").asText());
        assertThat(rejoined.path("groupConversationId").asText()).isEqualTo(group);
        JsonNode fresh = remaining.message(group, "重新加入后的消息");
        assertAck(fresh);
        assertThat(history(a, group).stream().map(item -> item.path("text").asText()))
            .contains("重新加入后的消息")
            .doesNotContain("旧资格消息", "群聊不受私信额度影响");
        assertThat(summary(a, group).path("unreadCount").asInt()).isPositive();
        a.write(
                "PUT",
                "/conversations/" + group + "/read",
                Map.of("readSeq", ack.path("seq").asText()))
            .error(400, "VALIDATION_FAILED");
        assertThat(summary(a, direct).path("remainingDirectMessages").asInt()).isZero();
      }
    }
  }

  @Test
  void pausedAndFullTripsRemainWritableButCancellationImmediatelyMakesGroupReadOnly()
      throws Exception {
    try (var owner = user();
        var a = user();
        var b = user()) {
      Trip trip = publish(owner, 2);
      join(owner, a, trip);
      String group = join(owner, b, trip).required("groupConversationId").asText();
      try (var wire = a.socket()) {
        owner.write("POST", "/trips/" + trip.id() + "/pause", null).expect(200);
        assertAck(wire.message(group, "暂停且满员仍可发言"));
        owner
            .write("POST", "/trips/" + trip.id() + "/cancel", Map.of("confirmed", true))
            .expect(200);
        assertThat(wire.message(group, "取消后不能发送").path("code").asText())
            .isEqualTo("GROUP_READ_ONLY");
        assertThat(summary(a, group).path("canSend").asBoolean()).isFalse();
        assertThat(history(a, group).stream().map(item -> item.path("text").asText()))
            .contains("暂停且满员仍可发言");
        assertThat(
                history(a, group).stream()
                    .filter(item -> item.path("kind").asText().equals("SYSTEM")))
            .hasSizeGreaterThanOrEqualTo(2);
      }
    }
  }

  @Test
  void naturalExpiryPreservesQualifiedGroupUntilExactTwentyFourHourDeadline() throws Exception {
    try (var owner = user();
        var a = user();
        var b = user();
        var late = user()) {
      Trip trip = publish(owner, 3);
      join(owner, a, trip);
      String group = join(owner, b, trip).required("groupConversationId").asText();
      String pending = apply(late, trip);
      try (var wire = a.socket()) {
        advanceTo(trip.end().minusMillis(1));
        assertAck(wire.message(group, "过期前"));
        advanceTo(trip.end());
        assertThat(owner.get("/trips/" + trip.id()).expect(200).path("status").asText())
            .isEqualTo("EXPIRED");
        assertAck(wire.message(group, "过期点仍可协调"));
        owner
            .write("POST", "/applications/" + pending + "/accept", null)
            .error(409, "TRIP_EXPIRED");
        advanceTo(trip.end().plus(24, ChronoUnit.HOURS).minusMillis(1));
        assertAck(wire.message(group, "归档前一毫秒"));
        advanceTo(trip.end().plus(24, ChronoUnit.HOURS));
        assertThat(wire.message(group, "归档点").path("code").asText()).isEqualTo("GROUP_READ_ONLY");
        advanceTo(trip.end().plus(24, ChronoUnit.HOURS).plusMillis(1));
        assertThat(wire.message(group, "归档后").path("code").asText()).isEqualTo("GROUP_READ_ONLY");
        assertThat(history(a, group).stream().map(item -> item.path("text").asText()))
            .contains("归档前一毫秒")
            .doesNotContain("归档点", "归档后");
        assertThat(summary(a, group).path("canSend").asBoolean()).isFalse();
      }
    }
  }

  @Test
  void expiryDoesNotRestoreSendingToAGroupAlreadyBelowThreePeople() throws Exception {
    try (var owner = user();
        var a = user();
        var b = user()) {
      Trip trip = publish(owner, 2);
      JsonNode acceptedA = join(owner, a, trip);
      String group = join(owner, b, trip).required("groupConversationId").asText();
      leave(a, acceptedA.required("participationId").asText());
      advanceTo(trip.end());
      try (var wire = b.socket()) {
        assertThat(wire.message(group, "不足三人过期也不能恢复").path("code").asText())
            .isEqualTo("GROUP_READ_ONLY");
        assertThat(summary(b, group).path("canSend").asBoolean()).isFalse();
      }
    }
  }

  private static void assertAck(JsonNode result) {
    assertThat(result.path("type").asText()).isEqualTo("message.ack");
  }
}
