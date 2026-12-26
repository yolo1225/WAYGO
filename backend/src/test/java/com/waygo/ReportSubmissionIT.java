package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;

import com.waygo.support.Issue5IntegrationSupport;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** #14: public API assertions deliberately follow the confirmed contract. */
class ReportSubmissionIT extends Issue5IntegrationSupport {
  @Test
  void feedbackUsesUnicodeCodePointsAndRejectsInvalidTargetShapes() throws Exception {
    try (var actor = user()) {
      for (String reason : new String[] {"", " \t\n", "a".repeat(1001), "😀".repeat(1001)}) {
        actor
            .write("POST", "/reports", Map.of("targetKind", "FEEDBACK", "reason", reason))
            .error(400, "VALIDATION_FAILED");
      }
      actor
          .write(
              "POST",
              "/reports",
              Map.of("targetKind", "FEEDBACK", "targetId", actor.id, "reason", "feedback"))
          .error(400, "VALIDATION_FAILED");
      for (String kind : new String[] {"USER", "TRIP", "MESSAGE", "UNKNOWN"}) {
        actor
            .write("POST", "/reports", Map.of("targetKind", kind, "reason", "reason"))
            .error(400, "VALIDATION_FAILED");
      }
      String report =
          actor
              .write(
                  "POST",
                  "/reports",
                  Map.of("targetKind", "FEEDBACK", "reason", "  " + "😀".repeat(1000) + "  "))
              .expect(201)
              .required("reportId")
              .asText();
      assertThat(
              jdbc.queryForObject(
                  "SELECT reason FROM report_case WHERE id=?", String.class, report))
          .isEqualTo("😀".repeat(1000));
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM report_evidence WHERE report_id=?", Integer.class, report))
          .isZero();
    }
  }

  @Test
  void idempotencyReplaysOriginalCaseButDifferentKeysCanReportAgain() throws Exception {
    try (var actor = user();
        var target = user()) {
      String key = UUID.randomUUID().toString();
      var body = Map.of("targetKind", "USER", "targetId", target.id, "reason", "abuse");
      var first = actor.write("POST", "/reports", body, key).expect(201);
      var replay = actor.write("POST", "/reports", body, key).expect(201);
      assertThat(replay).isEqualTo(first);
      actor
          .write(
              "POST",
              "/reports",
              Map.of("targetKind", "USER", "targetId", target.id, "reason", "different"),
              key)
          .error(409, "IDEMPOTENCY_CONFLICT");
      var another = actor.write("POST", "/reports", body).expect(201);
      assertThat(another.path("reportId").asText()).isNotEqualTo(first.path("reportId").asText());
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM report_case WHERE reporter_id=?", Integer.class, actor.id))
          .isEqualTo(2);
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM report_evidence e JOIN report_case r"
                      + " ON r.id=e.report_id WHERE r.reporter_id=?",
                  Integer.class,
                  actor.id))
          .isEqualTo(2);
    }
  }

  @Test
  void ownTargetsAndInvisibleTargetsAreRejectedWithoutCreatingCases() throws Exception {
    try (var actor = user();
        var target = user()) {
      Trip own = publish(actor, 2);
      for (var pair : Map.of("USER", actor.id, "TRIP", own.id()).entrySet()) {
        actor
            .write(
                "POST",
                "/reports",
                Map.of("targetKind", pair.getKey(), "targetId", pair.getValue(), "reason", "self"))
            .error(400, "VALIDATION_FAILED");
      }
      actor.write("PUT", "/me/blocks/" + target.id, null).expect(204);
      actor
          .write(
              "POST",
              "/reports",
              Map.of("targetKind", "USER", "targetId", target.id, "reason", "hidden"))
          .error(404, "NOT_FOUND");
      actor
          .write(
              "POST",
              "/reports",
              Map.of("targetKind", "TRIP", "targetId", "9223372036854775807", "reason", "missing"))
          .error(404, "NOT_FOUND");
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM report_case WHERE reporter_id=?", Integer.class, actor.id))
          .isZero();
    }
  }

  @Test
  void publicCasesAreAccountIsolatedAndDetailDoesNotDependOnListPage() throws Exception {
    try (var actor = user();
        var stranger = user()) {
      String first = feedback(actor, "private feedback reason");
      String second = feedback(actor, "another reason");
      jdbc.update(
          "UPDATE report_case SET status=3, public_result=?, updated_at=UTC_TIMESTAMP(3)"
              + " WHERE id=?",
          "public resolution",
          first);
      var page = actor.get("/me/reports?limit=1").expect(200);
      assertThat(items(page)).hasSize(1);
      assertThat(page.path("items").get(0).path("reportId").asText()).isEqualTo(second);
      String cursor = page.required("nextCursor").asText();
      var next = actor.get("/me/reports?limit=1&cursor=" + cursor).expect(200);
      assertThat(items(next)).hasSize(1);
      assertThat(next.path("items").get(0).path("reportId").asText()).isEqualTo(first);
      assertThat(next.path("nextCursor").isNull()).isTrue();
      var detail = actor.get("/me/reports/" + first).expect(200);
      assertPublic(detail);
      assertThat(detail.path("publicResult").asText()).isEqualTo("public resolution");
      assertThat(detail.path("status").asText()).isEqualTo("CLOSED");
      page.path("items").forEach(ReportSubmissionIT::assertPublic);
      next.path("items").forEach(ReportSubmissionIT::assertPublic);
      assertThat(items(actor.get("/me/reports?status=CLOSED").expect(200)))
          .extracting(item -> item.path("reportId").asText())
          .containsExactly(first);
      stranger.get("/me/reports/" + first).error(404, "NOT_FOUND");
      assertThat(items(stranger.get("/me/reports").expect(200))).isEmpty();
      stranger.get("/me/reports?cursor=" + cursor).error(400, "VALIDATION_FAILED");
      actor.get("/me/reports?status=CLOSED&cursor=" + cursor).error(400, "VALIDATION_FAILED");
      for (String query : new String[] {"limit=0", "limit=101", "cursor=broken", "status=UNKNOWN"})
        actor.get("/me/reports?" + query).error(400, "VALIDATION_FAILED");
    }
  }

  private String feedback(Session actor, String reason) throws Exception {
    return actor
        .write("POST", "/reports", Map.of("targetKind", "FEEDBACK", "reason", reason))
        .expect(201)
        .required("reportId")
        .asText();
  }

  @Test
  void oldDirectTextRemainsReportableAndSnapshotsOutliveMessages() throws Exception {
    try (var owner = user();
        var actor = user()) {
      Trip trip = publish(owner, 2);
      String conversation = consult(actor, trip);
      mutual(owner, actor);
      var ids = new java.util.ArrayList<Long>();
      try (var socket = owner.socket();
          var ownSocket = actor.socket()) {
        for (int i = 0; i < 7; i++) {
          var sender = i == 2 ? ownSocket : socket;
          String seq =
              sender
                  .message(conversation, "evidence-" + i + " phone 13800138000")
                  .required("seq")
                  .asText();
          ids.add(
              jdbc.queryForObject(
                  "SELECT id FROM chat_message WHERE conversation_id=?" + " AND seq_no=?",
                  Long.class,
                  conversation,
                  seq));
        }
      }
      actor
          .write(
              "POST",
              "/reports",
              Map.of(
                  "targetKind", "MESSAGE", "targetId", ids.get(2).toString(), "reason", "own text"))
          .error(400, "VALIDATION_FAILED");
      actor.write("PUT", "/me/blocks/" + owner.id, null).expect(204);
      String report =
          actor
              .write(
                  "POST",
                  "/reports",
                  Map.of(
                      "targetKind",
                      "MESSAGE",
                      "targetId",
                      ids.get(3).toString(),
                      "reason",
                      "old direct text"))
              .expect(201)
              .required("reportId")
              .asText();
      var evidence =
          jdbc.queryForList(
              "SELECT source_id FROM report_evidence WHERE report_id=?" + " ORDER BY position_no",
              Long.class,
              report);
      assertThat(evidence).containsExactlyElementsOf(ids.subList(1, 6));
      String snapshot =
          jdbc.queryForObject(
              "SELECT CAST(snapshot AS CHAR) FROM report_evidence"
                  + " WHERE report_id=? AND position_no=0",
              String.class,
              report);
      assertThat(snapshot)
          .contains("evidence-3", "13800138000")
          .doesNotContain("clientMessageId", "request_digest", "ciphertext");
      jdbc.update("DELETE FROM chat_message WHERE conversation_id=?", conversation);
      assertThat(
              jdbc.queryForObject(
                  "SELECT CAST(snapshot AS CHAR) FROM report_evidence"
                      + " WHERE report_id=? AND position_no=0",
                  String.class,
                  report))
          .isEqualTo(snapshot);
      assertPublic(actor.get("/me/reports/" + report).expect(200));
    }
  }

  @Test
  void groupVisibilityAndTextOnlyContextAreEnforced() throws Exception {
    try (var owner = user();
        var a = user();
        var b = user();
        var c = user()) {
      Trip trip = publish(owner, 3);
      join(owner, a, trip);
      join(owner, c, trip);
      String group =
          jdbc.queryForObject(
              "SELECT id FROM conversation WHERE trip_id=?", String.class, trip.id());
      String beforeJoin;
      try (var socket = owner.socket()) {
        beforeJoin = socket.message(group, "before-b-joined").required("seq").asText();
      }
      String participation = join(owner, b, trip).required("participationId").asText();
      String old = messageId(group, beforeJoin);
      b.write("POST", "/reports", reportMessage(old)).error(404, "NOT_FOUND");
      b.write("PUT", "/me/blocks/" + a.id, null).expect(204);
      String hidden;
      try (var socket = a.socket()) {
        hidden = messageId(group, socket.message(group, "hidden-text").required("seq").asText());
      }
      b.write("POST", "/reports", reportMessage(hidden)).error(404, "NOT_FOUND");
      String visible;
      try (var socket = owner.socket()) {
        visible = messageId(group, socket.message(group, "visible-text").required("seq").asText());
      }
      String report =
          b.write("POST", "/reports", reportMessage(visible))
              .expect(201)
              .required("reportId")
              .asText();
      assertThat(
              jdbc.queryForList(
                  "SELECT source_id FROM report_evidence WHERE report_id=?", String.class, report))
          .containsExactly(visible);
      String system =
          jdbc.queryForObject(
              "SELECT MIN(id) FROM chat_message WHERE conversation_id=?" + " AND kind=2",
              String.class,
              group);
      owner.write("POST", "/reports", reportMessage(system)).error(400, "VALIDATION_FAILED");
      leave(b, participation);
      b.write("POST", "/reports", reportMessage(visible)).error(404, "NOT_FOUND");
      assertPublic(b.get("/me/reports/" + report).expect(200));
    }
  }

  @Test
  void failedEvidenceWriteRollsBackCaseFactAndIdempotencySoSameKeyCanRetry() throws Exception {
    try (var owner = user();
        var actor = user()) {
      Trip trip = publish(owner, 2);
      String key = UUID.randomUUID().toString();
      var body = Map.of("targetKind", "TRIP", "targetId", trip.id(), "reason", "unsafe trip");
      jdbc.execute(
          "CREATE TRIGGER issue14_fail_evidence BEFORE INSERT ON report_evidence"
              + " FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected evidence failure'");
      try {
        actor.write("POST", "/reports", body, key).error(500, "INTERNAL_ERROR");
      } finally {
        jdbc.execute("DROP TRIGGER issue14_fail_evidence");
      }
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM report_case WHERE reporter_id=?", Integer.class, actor.id))
          .isZero();
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM trip_report_fact WHERE trip_id=?",
                  Integer.class,
                  trip.id()))
          .isZero();
      String report =
          actor.write("POST", "/reports", body, key).expect(201).required("reportId").asText();
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM trip_report_fact WHERE trip_id=?",
                  Integer.class,
                  trip.id()))
          .isEqualTo(1);
      actor.write("POST", "/reports", body).expect(201);
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM trip_report_fact WHERE trip_id=?",
                  Integer.class,
                  trip.id()))
          .isEqualTo(1);
      jdbc.update("DELETE FROM report_case WHERE reporter_id=?", actor.id);
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM report_evidence WHERE report_id=?", Integer.class, report))
          .isZero();
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM trip_report_fact WHERE trip_id=?",
                  Integer.class,
                  trip.id()))
          .isEqualTo(1);
    }
  }

  private String messageId(String conversation, String seq) {
    return jdbc.queryForObject(
        "SELECT id FROM chat_message WHERE conversation_id=? AND seq_no=?",
        String.class,
        conversation,
        seq);
  }

  @Test
  void concurrentSameKeyCreatesOneCaseAndSnapshotSurvivesProfileChangeAndBlock() throws Exception {
    try (var actor = user();
        var target = user()) {
      String key = UUID.randomUUID().toString();
      var body = Map.of("targetKind", "USER", "targetId", target.id, "reason", "concurrent report");
      var results =
          race(
              () -> actor.write("POST", "/reports", body, key).expect(201),
              () -> actor.write("POST", "/reports", body, key).expect(201));
      assertThat(results.get(0)).isEqualTo(results.get(1));
      String report = results.get(0).required("reportId").asText();
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM report_case WHERE reporter_id=?", Integer.class, actor.id))
          .isEqualTo(1);
      String before =
          jdbc.queryForObject(
              "SELECT CAST(snapshot AS CHAR) FROM report_evidence" + " WHERE report_id=?",
              String.class,
              report);
      assertThat(JSON.readTree(before).properties())
          .extracting(Map.Entry::getKey)
          .containsExactlyInAnyOrder("userId", "nickname");
      target.write("PATCH", "/me/profile", Map.of("nickname", "changed after report")).expect(200);
      target.write("PUT", "/me/blocks/" + actor.id, null).expect(204);
      assertThat(
              jdbc.queryForObject(
                  "SELECT CAST(snapshot AS CHAR) FROM report_evidence" + " WHERE report_id=?",
                  String.class,
                  report))
          .isEqualTo(before);
      assertThat(actor.write("POST", "/reports", body, key).expect(201)).isEqualTo(results.get(0));
      assertPublic(actor.get("/me/reports/" + report).expect(200));
      actor.write("POST", "/reports", body).error(404, "NOT_FOUND");
    }
  }

  private static Map<String, String> reportMessage(String id) {
    return Map.of("targetKind", "MESSAGE", "targetId", id, "reason", "message report");
  }

  @Test
  void tripSnapshotIsMinimalAndDoesNotChangeWhenTripIsUpdated() throws Exception {
    try (var owner = user();
        var actor = user()) {
      Trip trip = publish(owner, 2);
      String report =
          actor
              .write(
                  "POST",
                  "/reports",
                  Map.of("targetKind", "TRIP", "targetId", trip.id(), "reason", "trip report"))
              .expect(201)
              .required("reportId")
              .asText();
      String before =
          jdbc.queryForObject(
              "SELECT CAST(snapshot AS CHAR) FROM report_evidence" + " WHERE report_id=?",
              String.class,
              report);
      assertThat(JSON.readTree(before).properties())
          .extracting(Map.Entry::getKey)
          .containsExactlyInAnyOrder(
              "tripId", "origin", "destination", "departureStart", "departureEnd", "status");
      owner.write("POST", "/trips/" + trip.id() + "/cancel", Map.of("confirmed", true)).expect(200);
      assertThat(
              jdbc.queryForObject(
                  "SELECT CAST(snapshot AS CHAR) FROM report_evidence" + " WHERE report_id=?",
                  String.class,
                  report))
          .isEqualTo(before);
      assertPublic(actor.get("/me/reports/" + report).expect(200));
    }
  }

  @Test
  void persistedLegacyCardIsRejectedAndSkippedWhenSelectingNearestText() throws Exception {
    try (var owner = user();
        var actor = user()) {
      Trip trip = publish(owner, 2);
      join(owner, actor, trip);
      mutual(owner, actor);
      String conversation = consult(actor, trip);
      String request =
          actor
              .write(
                  "POST",
                  "/trips/" + trip.id() + "/contact-requests",
                  Map.of("recipientId", owner.id))
              .expect(201)
              .required("requestId")
              .asText();
      owner.write("POST", "/contact-requests/" + request + "/accept", null).expect(200);
      String card =
          owner
              .write(
                  "POST",
                  "/contact-requests/" + request + "/cards",
                  Map.of("kind", "WECHAT", "value", "must-never-enter-evidence", "confirmed", true))
              .expect(201)
              .required("cardId")
              .asText();
      var textIds = new java.util.ArrayList<String>();
      try (var socket = owner.socket()) {
        for (int i = 0; i < 2; i++)
          textIds.add(
              messageId(
                  conversation,
                  socket.message(conversation, "before-card-" + i).required("seq").asText()));
        // The schema supports historical CARD rows. Current #12 sharing itself does not add a chat
        // row.
        jdbc.update("UPDATE conversation SET last_seq=last_seq+1 WHERE id=?", conversation);
        jdbc.update(
            "INSERT INTO chat_message(conversation_id,seq_no,sender_id,kind,contact_card_id,created_at)"
                + " SELECT id,last_seq,?,3,?,UTC_TIMESTAMP(3) FROM conversation WHERE id=?",
            owner.id,
            card,
            conversation);
        String cardMessage =
            jdbc.queryForObject(
                "SELECT id FROM chat_message WHERE contact_card_id=?", String.class, card);
        actor.write("POST", "/reports", reportMessage(cardMessage)).error(400, "VALIDATION_FAILED");
        for (int i = 0; i < 3; i++)
          textIds.add(
              messageId(
                  conversation,
                  socket.message(conversation, "after-card-" + i).required("seq").asText()));
      }
      String report =
          actor
              .write("POST", "/reports", reportMessage(textIds.get(2)))
              .expect(201)
              .required("reportId")
              .asText();
      assertThat(
              jdbc.queryForList(
                  "SELECT source_id FROM report_evidence WHERE report_id=? ORDER BY position_no",
                  String.class,
                  report))
          .containsExactlyElementsOf(textIds);
      for (String snapshot :
          jdbc.queryForList(
              "SELECT CAST(snapshot AS CHAR) FROM report_evidence WHERE report_id=?",
              String.class,
              report))
        assertThat(snapshot)
            .doesNotContain("must-never-enter-evidence", "ciphertext", "contactCardId");
    }
  }

  private static void assertPublic(JsonNode item) {
    assertThat(item.properties())
        .extracting(Map.Entry::getKey)
        .containsExactlyInAnyOrder("reportId", "targetKind", "status", "createdAt", "publicResult");
  }
}
