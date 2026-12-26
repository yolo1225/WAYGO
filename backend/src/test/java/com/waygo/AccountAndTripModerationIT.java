package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;

import com.waygo.support.Issue5IntegrationSupport;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * #16 API, persistence, authorization cleanup and lifecycle contract. Business tests are opt-in.
 */
class AccountAndTripModerationIT extends Issue5IntegrationSupport {
  @Test
  void eachEndpointRequiresItsOwnPermissionAndListsOnlyMinimalSummaries() throws Exception {
    try (var ordinary = user();
        var users = user();
        var trips = user();
        var owner = user()) {
      grant(users, "USER_MANAGE");
      grant(trips, "TRIP_MANAGE");
      Trip trip = publish(owner, 2);
      ordinary.get("/admin/users").error(403, "FORBIDDEN");
      ordinary.get("/admin/trips").error(403, "FORBIDDEN");
      ordinary
          .write("PUT", "/admin/users/" + owner.id + "/status", state("DISABLED"))
          .error(403, "FORBIDDEN");
      ordinary
          .write("POST", "/admin/trips/" + trip.id() + "/cancel", cancellation())
          .error(403, "FORBIDDEN");
      users.get("/admin/trips").error(403, "FORBIDDEN");
      trips.get("/admin/users").error(403, "FORBIDDEN");
      users
          .write("POST", "/admin/trips/" + trip.id() + "/cancel", cancellation())
          .error(403, "FORBIDDEN");
      trips
          .write("PUT", "/admin/users/" + owner.id + "/status", state("DISABLED"))
          .error(403, "FORBIDDEN");
      var userPage = users.get("/admin/users?userId=" + owner.id + "&status=ACTIVE").expect(200);
      assertThat(items(userPage)).hasSize(1);
      assertThat(userPage.path("items").get(0).properties())
          .extracting(Map.Entry::getKey)
          .containsExactlyInAnyOrder("userId", "nickname", "status", "emailVerified");
      var tripPage =
          trips.get("/admin/trips?tripId=" + trip.id() + "&ownerId=" + owner.id).expect(200);
      assertThat(items(tripPage)).hasSize(1);
      assertThat(tripPage.path("items").get(0).properties())
          .extracting(Map.Entry::getKey)
          .containsExactlyInAnyOrder(
              "tripId",
              "version",
              "status",
              "paused",
              "capacity",
              "confirmedCount",
              "remainingSeats",
              "ownerId",
              "originText",
              "destinationText");
      for (String query :
          new String[] {"limit=0", "limit=101", "status=INVALID", "userId=0", "cursor=broken"})
        users.get("/admin/users?" + query).error(400, "VALIDATION_FAILED");
      for (String query :
          new String[] {
            "limit=0", "limit=101", "status=INVALID", "tripId=0", "ownerId=abc", "cursor=broken"
          }) trips.get("/admin/trips?" + query).error(400, "VALIDATION_FAILED");
    }
  }

  @Test
  void disableRevokesSessionAndSocketAndRestoreRequiresNewLoginWithoutRestoringSocialState()
      throws Exception {
    try (var admin = user();
        var target = user();
        var peer = user()) {
      grant(admin, "USER_MANAGE");
      Trip trip = publish(peer, 2);
      String conversation = consult(target, trip);
      try (var socket = target.socket()) {
        socket.message(conversation, "quota before disable").required("seq");
        target.write("PUT", "/me/blocks/" + peer.id, null).expect(204);
        long low = Math.min(Long.parseLong(target.id), Long.parseLong(peer.id));
        long high = Math.max(Long.parseLong(target.id), Long.parseLong(peer.id));
        var pair =
            jdbc.queryForMap(
                "SELECT low_dm_used,high_dm_used FROM user_pair WHERE low_user_id=? AND high_user_id=?",
                low,
                high);
        String key = UUID.randomUUID().toString();
        String path = "/admin/users/" + target.id + "/status";
        var first = admin.write("PUT", path, state("DISABLED"), key).expect(200);
        assertThat(first.path("status").asText()).isEqualTo("DISABLED");
        socket.closed.get(10, TimeUnit.SECONDS);
        target.get("/me").error(401, "AUTH_REQUIRED");
        login(target).error(401, "INVALID_CREDENTIALS");
        assertThat(
                jdbc.queryForObject(
                    "SELECT COUNT(*) FROM login_session WHERE user_id=?", Integer.class, target.id))
            .isZero();
        assertThat(admin.write("PUT", path, state("DISABLED"), key).expect(200)).isEqualTo(first);
        admin.write("PUT", path, state("DISABLED")).expect(200);
        assertThat(userAudits(target.id)).isEqualTo(1);
        assertThat(
                jdbc.queryForObject(
                    "SELECT reason FROM admin_audit WHERE object_kind='USER' AND object_id=?",
                    String.class,
                    target.id))
            .isEqualTo("private-moderation-reason");
        admin
            .write("PUT", path, Map.of("status", "DISABLED", "reason", "changed reason"), key)
            .error(409, "IDEMPOTENCY_CONFLICT");
        admin.write("PUT", path, state("ACTIVE")).expect(200);
        target.get("/me").error(401, "AUTH_REQUIRED");
        login(target).expect(200);
        assertThat(items(target.get("/me/blocks").expect(200)))
            .extracting(item -> item.path("userId").asText())
            .contains(peer.id);
        assertThat(
                jdbc.queryForMap(
                    "SELECT low_dm_used,high_dm_used FROM user_pair WHERE low_user_id=? AND high_user_id=?",
                    low,
                    high))
            .isEqualTo(pair);
        assertThat(userAudits(target.id)).isEqualTo(2);
        admin.write("PUT", path, state("ACTIVE")).expect(200);
        assertThat(userAudits(target.id)).isEqualTo(2);
      }
    }
  }

  @Test
  void statusRequiresReasonAndRejectsSelfDisableAndUnknownTargetsWithoutChanges() throws Exception {
    try (var admin = user();
        var target = user()) {
      grant(admin, "USER_MANAGE");
      for (Object body :
          List.of(
              Map.of("status", "DISABLED"),
              Map.of("status", "DISABLED", "reason", " \u2003"),
              Map.of("status", "DISABLED", "reason", "😀".repeat(1001)),
              Map.of("status", "UNKNOWN", "reason", "why"),
              Map.of("status", "ACTIVE", "reason", " "))) {
        admin
            .write("PUT", "/admin/users/" + target.id + "/status", body)
            .error(400, "VALIDATION_FAILED");
      }
      admin
          .write("PUT", "/admin/users/" + admin.id + "/status", state("DISABLED"))
          .error(400, "VALIDATION_FAILED");
      admin
          .write("PUT", "/admin/users/9223372036854775807/status", state("DISABLED"))
          .error(404, "NOT_FOUND");
      assertThat(userAudits(target.id)).isZero();
      target.get("/me").expect(200);
    }
  }

  @Test
  void disableDeletesAllContactSecretsButPreservesPendingApplicationsAndConfirmedMemberships()
      throws Exception {
    try (var admin = user();
        var owner = user();
        var target = user()) {
      grant(admin, "USER_MANAGE");
      Trip shared = publish(owner, 2);
      String participation = join(owner, target, shared).required("participationId").asText();
      String card = share(owner, target, shared);
      String firstRequest =
          jdbc.queryForObject("SELECT request_id FROM contact_card WHERE id=?", String.class, card);
      target.write("POST", "/contact-requests/" + firstRequest + "/close", null).expect(200);
      String undecided =
          target
              .write(
                  "POST",
                  "/trips/" + shared.id() + "/contact-requests",
                  Map.of("recipientId", owner.id))
              .expect(201)
              .required("requestId")
              .asText();
      Trip pendingTrip = publish(owner, 2);
      String pending = apply(target, pendingTrip);
      admin.write("PUT", "/admin/users/" + target.id + "/status", state("DISABLED")).expect(200);
      assertThat(
              jdbc.queryForObject(
                  "SELECT status FROM contact_request WHERE id=?", Integer.class, undecided))
          .isEqualTo(6);
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM contact_card_secret WHERE card_id=?", Integer.class, card))
          .isZero();
      assertThat(
              jdbc.queryForObject(
                  "SELECT invalid_reason FROM contact_card WHERE id=?", Integer.class, card))
          .isEqualTo(7);
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM current_participation WHERE participation_id=?",
                  Integer.class,
                  participation))
          .isEqualTo(1);
      assertThat(
              jdbc.queryForObject(
                  "SELECT status FROM trip_application WHERE id=?", Integer.class, pending))
          .isEqualTo(1);
      owner.write("POST", "/applications/" + pending + "/accept", null).error(409, "STATE_CHANGED");
      admin.write("PUT", "/admin/users/" + target.id + "/status", state("ACTIVE")).expect(200);
      login(target).expect(200);
      target.get("/contact-cards/" + card).error(404, "NOT_FOUND");
      owner.write("POST", "/applications/" + pending + "/accept", null).expect(200);
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM contact_card_secret WHERE card_id=?", Integer.class, card))
          .isZero();
    }
  }

  @Test
  void disabledPublisherIsHiddenButNecessaryArrangementsAndMemberExitRemainAvailable()
      throws Exception {
    try (var admin = user();
        var owner = user();
        var a = user();
        var b = user();
        var outsider = user()) {
      grant(admin, "USER_MANAGE");
      Trip trip = publish(owner, 3);
      String participation = join(owner, a, trip).required("participationId").asText();
      String group = join(owner, b, trip).required("groupConversationId").asText();
      admin.write("PUT", "/admin/users/" + owner.id + "/status", state("DISABLED")).expect(200);
      grant(admin, "TRIP_MANAGE");
      assertThat(
              items(
                  admin
                      .get("/admin/trips?tripId=" + trip.id() + "&ownerId=" + owner.id)
                      .expect(200)))
          .singleElement()
          .satisfies(item -> assertThat(item.path("status").asText()).isEqualTo("ACTIVE"));
      outsider.get("/users/" + owner.id + "/profile").error(404, "NOT_FOUND");
      outsider.get("/trips/" + trip.id()).error(404, "NOT_FOUND");
      assertThat(items(outsider.get("/trips").expect(200)))
          .extracting(item -> item.path("tripId").asText())
          .doesNotContain(trip.id());
      outsider.write("PUT", "/me/follows/" + owner.id, null).error(404, "NOT_FOUND");
      outsider.write("POST", "/trips/" + trip.id() + "/consultation", null).error(404, "NOT_FOUND");
      outsider
          .write("POST", "/trips/" + trip.id() + "/applications", Map.of())
          .error(404, "NOT_FOUND");
      assertThat(items(a.get("/me/trips?role=MEMBER").expect(200)))
          .anySatisfy(
              item -> {
                assertThat(item.path("tripId").asText()).isEqualTo(trip.id());
                assertThat(item.path("originText").asText()).isNotBlank();
              });
      try (var socket = b.socket()) {
        socket.message(group, "necessary group arrangement").required("seq");
      }
      leave(a, participation);
      assertThat(
              jdbc.queryForObject("SELECT status FROM trip WHERE id=?", Integer.class, trip.id()))
          .isEqualTo(1);
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM current_participation WHERE trip_id=?",
                  Integer.class,
                  trip.id()))
          .isEqualTo(2);
    }
  }

  @Test
  void adminCancellationUsesWholeLifecycleAndReplayDoesNotRepeatEffects() throws Exception {
    try (var admin = user();
        var owner = user();
        var a = user();
        var b = user();
        var applicant = user()) {
      grant(admin, "TRIP_MANAGE");
      Trip trip = publish(owner, 3);
      join(owner, a, trip);
      String group = join(owner, b, trip).required("groupConversationId").asText();
      String pending = apply(applicant, trip);
      String card = share(owner, a, trip);
      owner.write("POST", "/trips/" + trip.id() + "/pause", null).expect(200);
      String path = "/admin/trips/" + trip.id() + "/cancel", key = UUID.randomUUID().toString();
      var cancelled = admin.write("POST", path, cancellation(), key).expect(200);
      assertThat(cancelled.path("status").asText()).isEqualTo("CANCELLED");
      assertThat(cancelled.path("confirmedCount").asInt()).isZero();
      assertThat(admin.write("POST", path, cancellation(), key).expect(200)).isEqualTo(cancelled);
      admin.write("POST", path, cancellation()).error(409, "STATE_CHANGED");
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM current_participation WHERE trip_id=?",
                  Integer.class,
                  trip.id()))
          .isZero();
      assertThat(
              jdbc.queryForObject(
                  "SELECT status FROM trip_application WHERE id=?", Integer.class, pending))
          .isEqualTo(5);
      a.get("/contact-cards/" + card).error(404, "NOT_FOUND");
      assertThat(summary(a, group).path("canSend").asBoolean()).isFalse();
      assertThat(items(admin.get("/admin/trips?status=CANCELLED&tripId=" + trip.id()).expect(200)))
          .hasSize(1);
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM admin_audit WHERE object_kind='TRIP' AND object_id=?",
                  Integer.class,
                  trip.id()))
          .isEqualTo(1);
      for (Session recipient : List.of(owner, a, b, applicant)) {
        var notices =
            items(recipient.get("/notifications").expect(200)).stream()
                .filter(
                    item ->
                        item.path("tripId").asText().equals(trip.id())
                            && item.path("kind").asText().equals("TRIP_CANCELLED"))
                .toList();
        assertThat(notices).hasSize(1);
        assertThat(notices.getFirst().toString()).doesNotContain("private-moderation-reason");
      }
    }
  }

  @Test
  void cancellationRequiresConfirmationAndReasonAndRejectsExactExpiryBeforeScheduler()
      throws Exception {
    try (var admin = user();
        var owner = user()) {
      grant(admin, "TRIP_MANAGE");
      Trip trip = publish(owner, 2);
      String path = "/admin/trips/" + trip.id() + "/cancel";
      for (Object body :
          List.of(
              Map.of("reason", "why"),
              Map.of("confirmed", false, "reason", "why"),
              Map.of("confirmed", true),
              Map.of("confirmed", true, "reason", " \u2003")))
        admin.write("POST", path, body).error(400, "VALIDATION_FAILED");
      jdbc.update(
          "UPDATE trip SET departure_start=?,departure_end=? WHERE id=?",
          Timestamp.from(clock.instant().minusSeconds(60)),
          Timestamp.from(clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MILLIS)),
          trip.id());
      admin.write("POST", path, cancellation()).error(409, "STATE_CHANGED");
      assertThat(
              jdbc.queryForObject("SELECT status FROM trip WHERE id=?", Integer.class, trip.id()))
          .isEqualTo(1);
      assertThat(
              items(admin.get("/admin/trips?tripId=" + trip.id() + "&status=EXPIRED").expect(200)))
          .singleElement()
          .satisfies(item -> assertThat(item.path("status").asText()).isEqualTo("EXPIRED"));
    }
  }

  @Test
  void failedDisableAuditRollsBackStatusSessionsRequestsAndSecretDeletion() throws Exception {
    try (var admin = user();
        var owner = user();
        var target = user()) {
      grant(admin, "USER_MANAGE");
      Trip trip = publish(owner, 2);
      join(owner, target, trip);
      String card = share(owner, target, trip);
      String key = UUID.randomUUID().toString();
      jdbc.execute(
          "CREATE TRIGGER issue16_fail_audit BEFORE INSERT ON admin_audit FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='moderation audit failure'");
      try {
        admin
            .write("PUT", "/admin/users/" + target.id + "/status", state("DISABLED"), key)
            .error(500, "INTERNAL_ERROR");
      } finally {
        jdbc.execute("DROP TRIGGER issue16_fail_audit");
      }
      target.get("/me").expect(200);
      assertThat(target.get("/contact-cards/" + card).expect(200).path("value").asText())
          .isEqualTo("issue16-contact-value");
      assertThat(
              jdbc.queryForObject(
                  "SELECT status FROM user_account WHERE id=?", Integer.class, target.id))
          .isEqualTo(1);
      assertThat(userAudits(target.id)).isZero();
      admin
          .write("PUT", "/admin/users/" + target.id + "/status", state("DISABLED"), key)
          .expect(200);
      target.get("/me").error(401, "AUTH_REQUIRED");
    }
  }

  private String share(Session owner, Session recipient, Trip trip) throws Exception {
    String request =
        recipient
            .write(
                "POST",
                "/trips/" + trip.id() + "/contact-requests",
                Map.of("recipientId", owner.id))
            .expect(201)
            .required("requestId")
            .asText();
    owner.write("POST", "/contact-requests/" + request + "/accept", null).expect(200);
    return owner
        .write(
            "POST",
            "/contact-requests/" + request + "/cards",
            Map.of("kind", "WECHAT", "value", "issue16-contact-value", "confirmed", true))
        .expect(201)
        .required("cardId")
        .asText();
  }

  @Test
  void cardReadsCheckAccountStateEvenIfCleanupHasNotDeletedCiphertextYet() throws Exception {
    try (var owner = user();
        var recipient = user()) {
      Trip trip = publish(owner, 2);
      join(owner, recipient, trip);
      String card = share(owner, recipient, trip);
      recipient.get("/contact-cards/" + card).expect(200);
      // Model delayed cleanup without calling the new moderation implementation.
      jdbc.update("UPDATE user_account SET status=2 WHERE id=?", owner.id);
      try {
        assertThat(
                jdbc.queryForObject(
                    "SELECT COUNT(*) FROM contact_card_secret WHERE card_id=?",
                    Integer.class,
                    card))
            .isEqualTo(1);
        recipient.get("/contact-cards/" + card).error(404, "NOT_FOUND");
      } finally {
        jdbc.update("UPDATE user_account SET status=1 WHERE id=?", owner.id);
      }
    }
  }

  @Test
  void failedCancellationAuditRollsBackWholeLifecycleAndSameKeyCanRetry() throws Exception {
    try (var admin = user();
        var owner = user();
        var member = user();
        var applicant = user()) {
      grant(admin, "TRIP_MANAGE");
      Trip trip = publish(owner, 2);
      join(owner, member, trip);
      String pending = apply(applicant, trip);
      String card = share(owner, member, trip);
      int noticeCount =
          jdbc.queryForObject(
              "SELECT COUNT(*) FROM notification WHERE trip_id=?", Integer.class, trip.id());
      String path = "/admin/trips/" + trip.id() + "/cancel", key = UUID.randomUUID().toString();
      jdbc.execute(
          "CREATE TRIGGER issue16_fail_cancel_audit BEFORE INSERT ON admin_audit FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='cancel audit failure'");
      try {
        admin.write("POST", path, cancellation(), key).error(500, "INTERNAL_ERROR");
      } finally {
        jdbc.execute("DROP TRIGGER issue16_fail_cancel_audit");
      }
      assertThat(
              jdbc.queryForObject("SELECT status FROM trip WHERE id=?", Integer.class, trip.id()))
          .isEqualTo(1);
      assertThat(
              jdbc.queryForObject(
                  "SELECT status FROM trip_application WHERE id=?", Integer.class, pending))
          .isEqualTo(1);
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM current_participation WHERE trip_id=?",
                  Integer.class,
                  trip.id()))
          .isEqualTo(2);
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM notification WHERE trip_id=?", Integer.class, trip.id()))
          .isEqualTo(noticeCount);
      member.get("/contact-cards/" + card).expect(200);
      admin.write("POST", path, cancellation(), key).expect(200);
      assertThat(
              jdbc.queryForObject("SELECT status FROM trip WHERE id=?", Integer.class, trip.id()))
          .isEqualTo(2);
      member.get("/contact-cards/" + card).error(404, "NOT_FOUND");
    }
  }

  @Test
  void managementCursorsAreBoundToAccountFiltersAndSortByDescendingId() throws Exception {
    try (var first = user();
        var second = user();
        var owner = user()) {
      grant(first, "USER_MANAGE");
      grant(second, "USER_MANAGE");
      var users = first.get("/admin/users?limit=1").expect(200);
      String cursor = users.required("nextCursor").asText();
      assertThat(cursor).isNotEqualTo("null");
      var next = first.get("/admin/users?limit=1&cursor=" + cursor).expect(200);
      assertThat(Long.parseLong(next.path("items").get(0).path("userId").asText()))
          .isLessThan(Long.parseLong(users.path("items").get(0).path("userId").asText()));
      second.get("/admin/users?limit=1&cursor=" + cursor).error(400, "VALIDATION_FAILED");
      first
          .get("/admin/users?limit=1&status=ACTIVE&cursor=" + cursor)
          .error(400, "VALIDATION_FAILED");
      grant(first, "TRIP_MANAGE");
      grant(second, "TRIP_MANAGE");
      Trip old = publish(owner, 2), recent = publish(owner, 2);
      owner.write("POST", "/trips/" + old.id() + "/pause", null).expect(200);
      var trips = first.get("/admin/trips?limit=1&ownerId=" + owner.id).expect(200);
      assertThat(trips.path("items").get(0).path("tripId").asText()).isEqualTo(recent.id());
      String tripCursor = trips.required("nextCursor").asText();
      var earlier =
          first
              .get("/admin/trips?limit=1&ownerId=" + owner.id + "&cursor=" + tripCursor)
              .expect(200);
      assertThat(earlier.path("items").get(0).path("tripId").asText()).isEqualTo(old.id());
      assertThat(earlier.path("items").get(0).path("paused").asBoolean()).isTrue();
      assertThat(earlier.path("nextCursor").isNull()).isTrue();
      second
          .get("/admin/trips?limit=1&ownerId=" + owner.id + "&cursor=" + tripCursor)
          .error(400, "VALIDATION_FAILED");
      first.get("/admin/trips?limit=1&cursor=" + tripCursor).error(400, "VALIDATION_FAILED");
    }
  }

  private Reply login(Session actor) throws Exception {
    String email =
        jdbc.queryForObject(
            "SELECT email_normalized FROM user_account WHERE id=?", String.class, actor.id);
    return actor.write(
        "POST", "/auth/login", Map.of("email", email, "password", "WaygoFixture123"));
  }

  private int userAudits(String target) {
    return jdbc.queryForObject(
        "SELECT COUNT(*) FROM admin_audit WHERE object_kind='USER' AND object_id=?",
        Integer.class,
        target);
  }

  @Test
  void concurrentDisableAndAcceptancePreserveTheSerializedBusinessHistory() throws Exception {
    try (var admin = user();
        var owner = user();
        var applicant = user()) {
      grant(admin, "USER_MANAGE");
      Trip trip = publish(owner, 2);
      String application = apply(applicant, trip);
      var results =
          race(
              () ->
                  admin
                      .write("PUT", "/admin/users/" + applicant.id + "/status", state("DISABLED"))
                      .expect(200),
              () -> {
                var reply = owner.write("POST", "/applications/" + application + "/accept", null);
                if (reply.status() == 200) return reply.expect(200);
                reply.error(409, "STATE_CHANGED");
                return reply.body();
              });
      boolean accepted = results.get(1).path("status").asText().equals("ACCEPTED");
      assertThat(
              jdbc.queryForObject(
                  "SELECT status FROM trip_application WHERE id=?", Integer.class, application))
          .isEqualTo(accepted ? 2 : 1);
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM current_participation WHERE trip_id=? AND user_id=?",
                  Integer.class,
                  trip.id(),
                  applicant.id))
          .isEqualTo(accepted ? 1 : 0);
      owner
          .write("POST", "/applications/" + application + "/accept", null)
          .error(409, "STATE_CHANGED");
      applicant.get("/me").error(401, "AUTH_REQUIRED");
    }
  }

  @Test
  void concurrentAdminCancelAndAcceptanceLeaveNoCurrentMembersOrPendingApplication()
      throws Exception {
    try (var admin = user();
        var owner = user();
        var applicant = user()) {
      grant(admin, "TRIP_MANAGE");
      Trip trip = publish(owner, 2);
      String application = apply(applicant, trip);
      var results =
          race(
              () ->
                  admin
                      .write("POST", "/admin/trips/" + trip.id() + "/cancel", cancellation())
                      .expect(200),
              () -> {
                var reply = owner.write("POST", "/applications/" + application + "/accept", null);
                if (reply.status() == 200) return reply.expect(200);
                reply.error(409, "STATE_CHANGED");
                return reply.body();
              });
      boolean accepted = results.get(1).path("status").asText().equals("ACCEPTED");
      assertThat(
              jdbc.queryForObject("SELECT status FROM trip WHERE id=?", Integer.class, trip.id()))
          .isEqualTo(2);
      assertThat(
              jdbc.queryForObject(
                  "SELECT status FROM trip_application WHERE id=?", Integer.class, application))
          .isEqualTo(accepted ? 2 : 5);
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM current_application WHERE application_id=?",
                  Integer.class,
                  application))
          .isZero();
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM current_participation WHERE trip_id=?",
                  Integer.class,
                  trip.id()))
          .isZero();
      assertThat(
              items(applicant.get("/notifications").expect(200)).stream()
                  .filter(
                      item ->
                          item.path("tripId").asText().equals(trip.id())
                              && item.path("kind").asText().equals("TRIP_CANCELLED")))
          .hasSize(1);
    }
  }

  private static Map<String, String> state(String status) {
    return Map.of("status", status, "reason", "private-moderation-reason");
  }

  private static Map<String, Object> cancellation() {
    return Map.of("confirmed", true, "reason", "private-moderation-reason");
  }

  private void grant(Session actor, String permission) {
    String role = "issue16-" + UUID.randomUUID();
    jdbc.update("INSERT INTO role(code) VALUES(?)", role);
    Long id = jdbc.queryForObject("SELECT id FROM role WHERE code=?", Long.class, role);
    jdbc.update("INSERT INTO user_role(user_id,role_id) VALUES(?,?)", actor.id, id);
    jdbc.update(
        "INSERT INTO role_permission(role_id,permission_id) SELECT ?,id FROM permission WHERE code=?",
        id,
        permission);
  }
}
