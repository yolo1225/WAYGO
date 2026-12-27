package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;

import com.waygo.support.Issue5IntegrationSupport;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BlockVisibilityIT extends Issue5IntegrationSupport {
  @Test
  void ownBlacklistIsIdempotentPagedAndBoundToTheAccount() throws Exception {
    try (var a = user();
        var b = user();
        var c = user()) {
      a.write("PUT", "/me/blocks/" + a.id, null).error(400, "VALIDATION_FAILED");
      a.write("PUT", "/me/blocks/" + b.id, null).expect(204);
      a.write("PUT", "/me/blocks/" + b.id, null).expect(204);
      var initial = a.get("/me/blocks").expect(200);
      assertThat(items(initial)).hasSize(1);
      assertThat(initial.path("items").get(0).path("nickname").asText())
          .isEqualTo("Issue5 " + b.id);
      b.write("PATCH", "/me/profile", Map.of("nickname", "Updated blocked nickname")).expect(200);
      assertThat(a.get("/me/blocks").expect(200).path("items").get(0).path("nickname").asText())
          .isEqualTo("Updated blocked nickname");
      a.get("/users/" + b.id + "/profile").error(404, "NOT_FOUND");
      String blockedAt = initial.path("items").get(0).path("blockedAt").asText();
      assertThat(blockedAt).isNotBlank();
      assertThat(items(b.get("/me/blocks").expect(200))).isEmpty();
      a.write("PUT", "/me/blocks/" + c.id, null).expect(204);
      var page = a.get("/me/blocks?limit=1").expect(200);
      assertThat(items(page)).hasSize(1);
      assertThat(page.path("items").get(0).path("userId").asText()).isEqualTo(c.id);
      String cursor = page.required("nextCursor").asText();
      assertThat(cursor).isNotBlank().isNotEqualTo("null");
      var next = a.get("/me/blocks?limit=1&cursor=" + cursor).expect(200);
      assertThat(next.path("items").get(0).path("userId").asText()).isEqualTo(b.id);
      assertThat(next.path("items").get(0).path("blockedAt").asText()).isEqualTo(blockedAt);
      assertThat(next.path("nextCursor").isNull()).isTrue();
      assertThat(next.path("items").get(0).properties())
          .extracting(Map.Entry::getKey)
          .containsExactlyInAnyOrder("userId", "nickname", "blockedAt");
      b.get("/me/blocks?cursor=" + cursor).error(400, "VALIDATION_FAILED");
      a.get("/me/blocks?limit=0").error(400, "VALIDATION_FAILED");
      a.get("/me/blocks?limit=101").error(400, "VALIDATION_FAILED");
      a.write("DELETE", "/me/blocks/" + b.id, null).expect(204);
      a.write("DELETE", "/me/blocks/" + b.id, null).expect(204);
      assertThat(items(a.get("/me/blocks").expect(200)))
          .extracting(item -> item.path("userId").asText())
          .containsExactly(c.id);
    }
  }

  @Test
  void oldDirectHistoryAndReadPositionSurviveButSendingAndSocialDiscoveryStop() throws Exception {
    try (var owner = user();
        var member = user()) {
      Trip trip = publish(owner, 2);
      String conversation = consult(member, trip);
      String seq;
      try (var socket = member.socket()) {
        seq = socket.message(conversation, "before-block-history").required("seq").asText();
      }
      int quota = summary(member, conversation).path("remainingDirectMessages").asInt();
      mutual(owner, member);
      owner.write("PUT", "/me/blocks/" + member.id, null).expect(204);
      for (Session actor : List.of(owner, member)) {
        assertThat(history(actor, conversation))
            .extracting(item -> item.path("text").asText())
            .contains("before-block-history");
        assertThat(summary(actor, conversation).path("conversationId").asText())
            .isEqualTo(conversation);
        try (var socket = actor.socket()) {
          var denied = socket.message(conversation, "must-not-be-saved");
          assertThat(denied.path("code").asText()).isEqualTo("NOT_FOUND");
        }
      }
      var read =
          owner
              .write("PUT", "/conversations/" + conversation + "/read", Map.of("readSeq", seq))
              .expect(200);
      assertThat(read.path("unreadCount").asInt()).isZero();
      owner.get("/users/" + member.id + "/profile").error(404, "NOT_FOUND");
      member.get("/users/" + owner.id + "/profile").error(404, "NOT_FOUND");
      member.get("/trips/" + trip.id()).error(404, "NOT_FOUND");
      member.write("PUT", "/me/follows/" + owner.id, null).error(404, "NOT_FOUND");
      member.write("POST", "/trips/" + trip.id() + "/consultation", null).error(404, "NOT_FOUND");
      member
          .write("POST", "/trips/" + trip.id() + "/applications", Map.of())
          .error(404, "NOT_FOUND");
      member.write("PUT", "/me/blocks/" + owner.id, null).expect(204);
      owner.write("DELETE", "/me/blocks/" + member.id, null).expect(204);
      member.get("/users/" + owner.id + "/profile").error(404, "NOT_FOUND");
      member.write("DELETE", "/me/blocks/" + owner.id, null).expect(204);
      var relation = member.get("/users/" + owner.id + "/relationship").expect(200);
      assertThat(relation.path("following").asBoolean()).isFalse();
      assertThat(relation.path("followedBy").asBoolean()).isFalse();
      assertThat(summary(member, conversation).path("remainingDirectMessages").asInt())
          .isEqualTo(quota);
      assertThat(history(owner, conversation))
          .extracting(item -> item.path("text").asText())
          .doesNotContain("must-not-be-saved");
    }
  }

  @Test
  void blockTerminatesPendingApplicationsAndPermanentlyDeletesCardSecrets() throws Exception {
    try (var owner = user();
        var member = user()) {
      Trip shared = publish(owner, 2);
      join(owner, member, shared);
      Trip pendingTrip = publish(owner, 2);
      String pending = apply(member, pendingTrip);
      mutual(owner, member);
      String request =
          member
              .write(
                  "POST",
                  "/trips/" + shared.id() + "/contact-requests",
                  Map.of("recipientId", owner.id))
              .expect(201)
              .required("requestId")
              .asText();
      owner.write("POST", "/contact-requests/" + request + "/accept", null).expect(200);
      String card =
          member
              .write(
                  "POST",
                  "/contact-requests/" + request + "/cards",
                  Map.of("kind", "WECHAT", "value", "block-private-secret", "confirmed", true))
              .expect(201)
              .required("cardId")
              .asText();
      owner.get("/contact-cards/" + card).expect(200);
      owner.write("PUT", "/me/blocks/" + member.id, null).expect(204);
      owner.get("/contact-cards/" + card).error(404, "NOT_FOUND");
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from contact_card_secret where card_id=?", Long.class, card))
          .isZero();
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from current_application where application_id=?",
                  Long.class,
                  pending))
          .isZero();
      var application =
          items(member.get("/me/applications").expect(200)).stream()
              .filter(item -> item.path("applicationId").asText().equals(pending))
              .findFirst()
              .orElseThrow();
      assertThat(application.path("status").asText()).isEqualTo("TERMINATED");
      assertThat(application.path("closeReason").asText()).isEqualTo("BLOCKED");
      owner.write("DELETE", "/me/blocks/" + member.id, null).expect(204);
      owner.get("/contact-cards/" + card).error(404, "NOT_FOUND");
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from current_application where application_id=?",
                  Long.class,
                  pending))
          .isZero();
    }
  }

  @Test
  void sharedTripKeepsMembershipAndSystemNoticesWhileBlockedGroupMessagesStayHiddenAfterUnblock()
      throws Exception {
    try (var owner = user();
        var a = user();
        var b = user()) {
      Trip trip = publish(owner, 3);
      String participation = join(owner, a, trip).required("participationId").asText();
      String group = join(owner, b, trip).required("groupConversationId").asText();
      owner.write("PUT", "/me/blocks/" + a.id, null).expect(204);
      var members = items(a.get("/trips/" + trip.id() + "/members").expect(200));
      assertThat(members).hasSize(3);
      var chat = app.getBean(com.waygo.chat.service.ConversationService.class);
      var ownerRow =
          members.stream()
              .filter(item -> item.path("userId").asText().equals(owner.id))
              .findFirst()
              .orElseThrow();
      assertThat(ownerRow.path("nickname").isNull()).isTrue();
      assertThat(items(a.get("/me/trips?role=MEMBER").expect(200)))
          .anySatisfy(item -> assertThat(item.path("tripId").asText()).isEqualTo(trip.id()));
      long ownerUnread = summary(owner, group).path("unreadCount").asLong();
      long bUnread = summary(b, group).path("unreadCount").asLong();
      String hiddenSeq;
      try (var socket = a.socket()) {
        hiddenSeq = socket.message(group, "hidden-during-block").required("seq").asText();
      }
      assertThat(
              chat.canReceive(
                  Long.parseLong(owner.id), Long.parseLong(group), Long.parseLong(hiddenSeq)))
          .isFalse();
      assertThat(
              chat.canReceive(
                  Long.parseLong(b.id), Long.parseLong(group), Long.parseLong(hiddenSeq)))
          .isTrue();
      try (var socket = b.socket()) {
        socket.message(group, "third-person-visible").required("seq");
      }
      assertThat(history(owner, group))
          .extracting(item -> item.path("text").asText())
          .contains("third-person-visible")
          .doesNotContain("hidden-during-block");
      assertThat(history(b, group))
          .extracting(item -> item.path("text").asText())
          .contains("hidden-during-block");
      assertThat(summary(owner, group).path("lastVisibleMessage").path("text").asText())
          .isEqualTo("third-person-visible");
      assertThat(summary(owner, group).path("unreadCount").asLong()).isEqualTo(ownerUnread + 1);
      assertThat(summary(b, group).path("unreadCount").asLong()).isEqualTo(bUnread + 1);
      owner.write("DELETE", "/me/blocks/" + a.id, null).expect(204);
      assertThat(history(owner, group))
          .extracting(item -> item.path("text").asText())
          .doesNotContain("hidden-during-block");
      try (var socket = a.socket()) {
        socket.message(group, "after-unblock-visible").required("seq");
      }
      assertThat(history(owner, group))
          .extracting(item -> item.path("text").asText())
          .contains("after-unblock-visible");
      owner.write("PUT", "/me/blocks/" + a.id, null).expect(204);
      leave(a, participation);
      assertThat(history(owner, group))
          .anySatisfy(
              item -> assertThat(item.path("systemCode").asText()).isEqualTo("MEMBER_LEFT"));
    }
  }

  @Test
  void concurrentBlockAndDirectSendLeaveNoSendPermissionOrRestoredQuota() throws Exception {
    try (var owner = user();
        var member = user()) {
      Trip trip = publish(owner, 2);
      String conversation = consult(member, trip);
      try (var socket = member.socket()) {
        var results =
            race(
                () -> owner.write("PUT", "/me/blocks/" + member.id, null).expect(204),
                () -> socket.message(conversation, "racing-block-message"));
        var response = results.get(1);
        boolean sent = response.has("seq");
        if (!sent) assertThat(response.path("code").asText()).isEqualTo("NOT_FOUND");
        assertThat(history(owner, conversation)).hasSize(sent ? 1 : 0);
        assertThat(socket.message(conversation, "after-block-rejected").path("code").asText())
            .isEqualTo("NOT_FOUND");
        owner.write("DELETE", "/me/blocks/" + member.id, null).expect(204);
        assertThat(summary(member, conversation).path("remainingDirectMessages").asInt())
            .isEqualTo(sent ? 4 : 5);
      }
    }
  }

  @Test
  void failureInBlockHistoryRollsBackBlockAndFollowChanges() throws Exception {
    try (var a = user();
        var b = user()) {
      mutual(a, b);
      Trip shared = publish(a, 2);
      join(a, b, shared);
      Trip pendingTrip = publish(a, 2);
      String pending = apply(b, pendingTrip);
      String request =
          b.write(
                  "POST",
                  "/trips/" + shared.id() + "/contact-requests",
                  Map.of("recipientId", a.id))
              .expect(201)
              .required("requestId")
              .asText();
      a.write("POST", "/contact-requests/" + request + "/accept", null).expect(200);
      String card =
          b.write(
                  "POST",
                  "/contact-requests/" + request + "/cards",
                  Map.of("kind", "WECHAT", "value", "rollback-secret", "confirmed", true))
              .expect(201)
              .required("cardId")
              .asText();
      jdbc.execute(
          "CREATE TRIGGER issue13_fail_history BEFORE INSERT ON user_block_history FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected block failure'");
      try {
        a.write("PUT", "/me/blocks/" + b.id, null).error(500, "INTERNAL_ERROR");
      } finally {
        jdbc.execute("DROP TRIGGER issue13_fail_history");
      }
      assertThat(items(a.get("/me/blocks").expect(200))).isEmpty();
      assertThat(a.get("/contact-cards/" + card).expect(200).path("value").asText())
          .isEqualTo("rollback-secret");
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from current_application where application_id=?",
                  Long.class,
                  pending))
          .isEqualTo(1);
      assertThat(a.get("/users/" + b.id + "/relationship").expect(200).path("mutual").asBoolean())
          .isTrue();
      a.write("PUT", "/me/blocks/" + b.id, null).expect(204);
    }
  }
}
