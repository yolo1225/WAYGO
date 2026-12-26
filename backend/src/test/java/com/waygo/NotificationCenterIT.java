package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;

import com.waygo.events.service.NotificationEventService;
import com.waygo.support.Issue5IntegrationSupport;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class NotificationCenterIT extends Issue5IntegrationSupport {
  @Test
  void applicationNotificationsReachTheApplicantOrTripOwnerAsSpecified() throws Exception {
    try (var owner = user();
        var acceptedApplicant = user();
        var rejectedApplicant = user();
        var withdrawingApplicant = user()) {
      Trip trip = publish(owner, 3);

      String acceptedId = application(acceptedApplicant, trip);
      assertNotice(owner.id, trip, "APPLICATION_NEW");
      JsonNode newApplicationNotice = findNotice(owner, "APPLICATION_NEW");
      assertThat(newApplicationNotice.path("tripId").asText()).isEqualTo(trip.id());
      assertThat(newApplicationNotice.path("applicationId").asText()).isEqualTo(acceptedId);
      JsonNode accepted =
          owner.write("POST", "/applications/" + acceptedId + "/accept", null).expect(200);
      assertNotice(acceptedApplicant.id, trip, "APPLICATION_ACCEPTED");
      JsonNode acceptedNotice = findNotice(acceptedApplicant, "APPLICATION_ACCEPTED");
      assertThat(acceptedNotice.path("tripId").asText()).isEqualTo(trip.id());
      assertThat(acceptedNotice.path("applicationId").asText()).isEqualTo(acceptedId);
      acceptedApplicant
          .write(
              "POST",
              "/participations/" + accepted.path("participationId").asText() + "/leave",
              java.util.Map.of("confirmed", true))
          .expect(200);
      assertNotice(owner.id, trip, "MEMBER_LEFT");
      assertNotice(acceptedApplicant.id, trip, "MEMBER_LEFT");

      String rejectedId = application(rejectedApplicant, trip);
      owner.write("POST", "/applications/" + rejectedId + "/reject", null).expect(200);
      assertNotice(rejectedApplicant.id, trip, "APPLICATION_REJECTED");

      String withdrawnId = application(withdrawingApplicant, trip);
      withdrawingApplicant
          .write("POST", "/applications/" + withdrawnId + "/withdraw", null)
          .expect(200);
      assertNotice(owner.id, trip, "APPLICATION_WITHDRAWN");
      assertThat(countNotice(rejectedApplicant.id, trip, "APPLICATION_REJECTED")).isEqualTo(1);
      assertThat(countNotice(owner.id, trip, "APPLICATION_ACCEPTED")).isZero();
    }
  }

  @Test
  void connectedRecipientGetsOnlyARefreshHintAfterNotificationCommit() throws Exception {
    try (var owner = user();
        var applicant = user();
        var socket = owner.socket()) {
      Trip trip = publish(owner, 1);

      application(applicant, trip);

      JsonNode hint =
          socket.take(frame -> frame.path("type").asText().equals("notifications.changed"));
      assertThat(hint.size()).isEqualTo(1);
      assertThat(findNotice(owner, "APPLICATION_NEW").path("tripId").asText()).isEqualTo(trip.id());
    }
  }

  @Test
  void memberAndTripLifecycleChangesNotifyAffectedUsers() throws Exception {
    try (var owner = user();
        var member = user();
        var secondMember = user();
        var pendingApplicant = user()) {
      Trip trip = publish(owner, 3);
      join(owner, member, trip);
      JsonNode joined = join(owner, secondMember, trip);
      assertNotice(owner.id, trip, "MEMBER_JOINED");
      assertNotice(member.id, trip, "MEMBER_JOINED");
      assertNotice(secondMember.id, trip, "MEMBER_JOINED");
      application(pendingApplicant, trip);

      JsonNode details = owner.get("/trips/" + trip.id()).expect(200);
      owner
          .write(
              "PATCH",
              "/trips/" + trip.id(),
              java.util.Map.of("version", details.path("version").asText(), "notes", "集合点已更新"))
          .expect(200);
      assertNotice(member.id, trip, "TRIP_UPDATED");
      assertNotice(pendingApplicant.id, trip, "TRIP_UPDATED");

      owner
          .write("POST", "/trips/" + trip.id() + "/cancel", java.util.Map.of("confirmed", true))
          .expect(200);
      assertNotice(member.id, trip, "TRIP_CANCELLED");
      assertNotice(pendingApplicant.id, trip, "TRIP_CANCELLED");
      assertThat(joined.path("participationId").isTextual()).isTrue();
    }

    try (var owner = user();
        var member = user();
        var pendingApplicant = user()) {
      Trip trip = publish(owner, 2);
      join(owner, member, trip);
      application(pendingApplicant, trip);
      advanceTo(trip.end());
      assertNotice(member.id, trip, "TRIP_EXPIRED");
      assertNotice(pendingApplicant.id, trip, "TRIP_EXPIRED");
    }
  }

  @Test
  void listIsPrivateSortedFilteredAndPaginatedWithTotalUnreadCount() throws Exception {
    try (var owner = user();
        var stranger = user()) {
      Trip trip = publish(owner, 2);
      long oldest = notice(owner.id, trip, "APPLICATION_NEW", false);
      long middle = notice(owner.id, trip, "TRIP_UPDATED", true);
      long newest = notice(owner.id, trip, "TRIP_CANCELLED", false);

      JsonNode first = owner.get("/notifications?limit=2").expect(200);
      assertThat(first.path("unreadCount").asInt()).isEqualTo(2);
      assertThat(ids(first)).containsExactly(newest, middle);
      assertThat(first.path("nextCursor").asText()).isNotBlank();
      for (JsonNode item : items(first)) {
        assertThat(item.has("text")).isFalse();
        assertThat(item.has("body")).isFalse();
        assertThat(item.has("contactValue")).isFalse();
      }
      JsonNode second =
          owner
              .get("/notifications?limit=2&cursor=" + first.path("nextCursor").asText())
              .expect(200);
      assertThat(ids(second)).containsExactly(oldest);
      assertThat(second.path("nextCursor").isNull()).isTrue();

      JsonNode unread = owner.get("/notifications?unreadOnly=true&limit=10").expect(200);
      assertThat(unread.path("unreadCount").asInt()).isEqualTo(2);
      assertThat(ids(unread)).containsExactly(newest, oldest);
      JsonNode strangerPage = stranger.get("/notifications").expect(200);
      assertThat(items(strangerPage)).isEmpty();
      assertThat(strangerPage.path("unreadCount").asInt()).isZero();
    }
  }

  @Test
  void individualReadIsIdempotentAndRejectsAnotherUsersNotification() throws Exception {
    try (var owner = user();
        var stranger = user()) {
      Trip trip = publish(owner, 1);
      long id = notice(owner.id, trip, "APPLICATION_NEW", false);

      JsonNode first = owner.write("PUT", "/notifications/" + id + "/read", null).expect(200);
      Thread.sleep(20);
      JsonNode repeated = owner.write("PUT", "/notifications/" + id + "/read", null).expect(200);
      assertThat(repeated.path("readAt").asText()).isEqualTo(first.path("readAt").asText());
      stranger.write("PUT", "/notifications/" + id + "/read", null).error(404, "NOT_FOUND");
    }
  }

  @Test
  void batchReadStopsAtTheObservedNotificationId() throws Exception {
    try (var owner = user()) {
      Trip trip = publish(owner, 1);
      long first = notice(owner.id, trip, "APPLICATION_NEW", false);
      long boundary = notice(owner.id, trip, "TRIP_UPDATED", false);
      JsonNode observed = owner.get("/notifications?limit=10").expect(200);
      assertThat(ids(observed).getFirst()).isEqualTo(boundary);
      long afterBoundary = notice(owner.id, trip, "TRIP_CANCELLED", false);

      owner
          .write(
              "PUT",
              "/notifications/read",
              java.util.Map.of(
                  "throughId", observed.path("items").get(0).path("notificationId").asText()))
          .expect(200);

      JsonNode page = owner.get("/notifications?limit=10").expect(200);
      assertThat(page.path("unreadCount").asInt()).isEqualTo(1);
      assertThat(
              items(page).stream()
                  .filter(item -> item.path("readAt").isNull())
                  .map(item -> item.path("notificationId").asLong()))
          .containsExactly(afterBoundary);
      assertThat(
              items(page).stream()
                  .filter(item -> item.path("readAt").isTextual())
                  .map(item -> item.path("notificationId").asLong()))
          .contains(first, boundary);
    }
  }

  @Test
  void failedNotificationInsertRollsBackApplicationAndCanBeRetried() throws Exception {
    try (var owner = user();
        var applicant = user()) {
      Trip trip = publish(owner, 1);
      long eventsBefore =
          jdbc.queryForObject(
              "select count(*) from outbox_event where event_type='APPLICATION_SUBMITTED'",
              Long.class);
      jdbc.execute(
          "CREATE TRIGGER issue11_fail_notification BEFORE INSERT ON notification FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected notification failure'");
      try {
        applicant
            .write("POST", "/trips/" + trip.id() + "/applications", java.util.Map.of())
            .expect(500);
      } finally {
        jdbc.execute("DROP TRIGGER issue11_fail_notification");
      }
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from trip_application where trip_id=?",
                  Long.class,
                  Long.parseLong(trip.id())))
          .isZero();
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from outbox_event where event_type='APPLICATION_SUBMITTED'",
                  Long.class))
          .isEqualTo(eventsBefore);

      applicant
          .write("POST", "/trips/" + trip.id() + "/applications", java.util.Map.of())
          .expect(201);
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from notification where recipient_id=? and trip_id=? and kind='APPLICATION_NEW'",
                  Long.class,
                  Long.parseLong(owner.id),
                  Long.parseLong(trip.id())))
          .isEqualTo(1);
    }
  }

  private long notice(String recipientId, Trip trip, String kind, boolean read) {
    NotificationEventService events = app.getBean(NotificationEventService.class);
    long eventId = events.createEvent(kind, Long.parseLong(trip.id()));
    events.notifyUser(Long.parseLong(recipientId), Long.parseLong(trip.id()), eventId, kind);
    long id = jdbc.queryForObject("select max(id) from notification", Long.class);
    if (read) jdbc.update("update notification set read_at=utc_timestamp(3) where id=?", id);
    return id;
  }

  private String application(Session applicant, Trip trip) throws Exception {
    return applicant
        .write("POST", "/trips/" + trip.id() + "/applications", java.util.Map.of())
        .expect(201)
        .path("applicationId")
        .asText();
  }

  private long countNotice(String recipientId, Trip trip, String kind) {
    return jdbc.queryForObject(
        "select count(*) from notification where recipient_id=? and trip_id=? and kind=?",
        Long.class,
        Long.parseLong(recipientId),
        Long.parseLong(trip.id()),
        kind);
  }

  private void assertNotice(String recipientId, Trip trip, String kind) {
    assertThat(countNotice(recipientId, trip, kind))
        .as("notification %s for user %s and trip %s", kind, recipientId, trip.id())
        .isPositive();
  }

  private JsonNode findNotice(Session recipient, String kind) throws Exception {
    return items(recipient.get("/notifications?limit=100").expect(200)).stream()
        .filter(item -> item.path("kind").asText().equals(kind))
        .findFirst()
        .orElseThrow(() -> new AssertionError("Notification missing: " + kind));
  }

  private List<Long> ids(JsonNode page) {
    return items(page).stream().map(item -> item.path("notificationId").asLong()).toList();
  }
}
