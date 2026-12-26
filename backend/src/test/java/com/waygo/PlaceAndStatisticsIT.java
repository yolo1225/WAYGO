package com.waygo;

import static org.assertj.core.api.Assertions.*;

import com.waygo.support.Issue5IntegrationSupport;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlaceAndStatisticsIT extends Issue5IntegrationSupport {
  @Test
  void placePermissionsNormalizationIdempotencyAndDisabledNameReservation() throws Exception {
    try (var admin = user();
        var ordinary = user()) {
      grant(admin, "PLACE_MANAGE");
      ordinary.get("/admin/places").error(403, "FORBIDDEN");
      ordinary.write("POST", "/admin/places", Map.of("name", "denied")).error(403, "FORBIDDEN");
      ordinary.write("PATCH", "/admin/places/1", Map.of("enabled", false)).error(403, "FORBIDDEN");
      String name = "I Test " + UUID.randomUUID(), key = UUID.randomUUID().toString();
      var created =
          admin.write("POST", "/admin/places", Map.of("name", "  " + name + "  "), key).expect(201);
      String id = created.path("placeId").asText();
      assertThat(created.path("name").asText()).isEqualTo(name);
      assertThat(
              admin
                  .write("POST", "/admin/places", Map.of("name", "  " + name + "  "), key)
                  .expect(201))
          .isEqualTo(created);
      admin
          .write("POST", "/admin/places", Map.of("name", name + "other"), key)
          .error(409, "IDEMPOTENCY_CONFLICT");
      admin.write("PATCH", "/admin/places/" + id, Map.of("enabled", false)).expect(200);
      admin
          .write("POST", "/admin/places", Map.of("name", name.toLowerCase(java.util.Locale.ROOT)))
          .error(409, "STATE_CHANGED");
      long audits =
          count(
              "SELECT COUNT(*) FROM admin_audit WHERE object_kind='PLACE' AND object_id=?",
              Long.parseLong(id));
      admin.write("PATCH", "/admin/places/" + id, Map.of("enabled", false)).expect(200);
      assertThat(
              count(
                  "SELECT COUNT(*) FROM admin_audit WHERE object_kind='PLACE' AND object_id=?",
                  Long.parseLong(id)))
          .isEqualTo(audits);
      assertThat(
              admin.get("/admin/places?enabled=false&q=" + id).expect(200).path("items").isArray())
          .isTrue();
      admin
          .write("PATCH", "/admin/places/" + id, Map.of("enabled", "false"))
          .error(400, "VALIDATION_FAILED");
      admin.write("PATCH", "/admin/places/" + id, Map.of()).error(400, "VALIDATION_FAILED");
    }
  }

  @Test
  void placeAuditFailureRollsBackBothNameAndEnabledAndKeyCanRetry() throws Exception {
    try (var admin = user()) {
      grant(admin, "PLACE_MANAGE");
      String name = "rollback-" + UUID.randomUUID();
      String id =
          admin
              .write("POST", "/admin/places", Map.of("name", name))
              .expect(201)
              .path("placeId")
              .asText();
      jdbc.execute(
          "CREATE TRIGGER fail_place_audit BEFORE INSERT ON admin_audit FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='place audit failure'");
      String key = UUID.randomUUID().toString();
      try {
        assertThat(
                admin
                    .write(
                        "PATCH",
                        "/admin/places/" + id,
                        Map.of("name", name + "new", "enabled", false),
                        key)
                    .status())
            .isEqualTo(500);
        assertThat(jdbc.queryForMap("SELECT name,enabled FROM place WHERE id=?", id))
            .containsEntry("name", name)
            .containsEntry("enabled", true);
      } finally {
        jdbc.execute("DROP TRIGGER fail_place_audit");
      }
      admin
          .write(
              "PATCH", "/admin/places/" + id, Map.of("name", name + "new", "enabled", false), key)
          .expect(200);
    }
  }

  @Test
  void operatorOnlyEmptyStatisticsHaveExactlyEightFieldsAndCoverageHeaders() throws Exception {
    try (var operator = user();
        var ordinary = user()) {
      operator(operator);
      ordinary
          .get("/admin/statistics?fromDate=1990-01-01&toDate=1990-01-01")
          .error(403, "FORBIDDEN");
      var reply = operator.get("/admin/statistics?fromDate=1990-01-01&toDate=1990-01-01");
      var result = reply.expect(200);
      assertThat(result.properties())
          .extracting(Map.Entry::getKey)
          .containsExactlyInAnyOrder(
              "published",
              "withApplications",
              "everConfirmed",
              "cancelled",
              "expired",
              "medianFirstConfirmationSeconds",
              "repeatUserRate",
              "reportedTripRate");
      assertThat(result.path("published").asLong()).isZero();
      assertThat(result.path("withApplications").asLong()).isZero();
      assertThat(result.path("everConfirmed").asLong()).isZero();
      assertThat(result.path("cancelled").asLong()).isZero();
      assertThat(result.path("expired").asLong()).isZero();
      for (String field :
          new String[] {"medianFirstConfirmationSeconds", "repeatUserRate", "reportedTripRate"})
        assertThat(result.path(field).isNull()).isTrue();
      assertThat(reply.header("X-Statistics-As-Of")).isNotBlank();
      assertThat(reply.header("X-Report-Fact-Coverage-Start")).isNotBlank();
      for (String query :
          new String[] {
            "", "?fromDate=2027-02-30&toDate=2027-03-01", "?fromDate=2027-02-02&toDate=2027-02-01"
          }) operator.get("/admin/statistics" + query).error(400, "VALIDATION_FAILED");
    }
  }

  @Test
  void statisticsUseHistoricalParticipationDirectReportFactsAndShanghaiHalfOpenBoundary()
      throws Exception {
    try (var operator = user();
        var owner = user();
        var member = user()) {
      operator(operator);
      var first = publish(owner, 2);
      var second = publish(owner, 2);
      var outside = publish(owner, 2);
      String application = apply(member, first);
      String withdrawn = apply(member, second);
      member.write("POST", "/applications/" + withdrawn + "/withdraw", null).expect(200);
      owner.write("POST", "/applications/" + application + "/accept", null).expect(200);
      Instant start = Instant.parse("2010-01-01T16:00:00Z");
      jdbc.update(
          "UPDATE trip SET created_at=?,departure_start=?,departure_end=? WHERE id IN (?,?)",
          Timestamp.from(start),
          Timestamp.from(start.plusSeconds(10)),
          Timestamp.from(start.plusSeconds(20)),
          first.id(),
          second.id());
      jdbc.update(
          "UPDATE trip SET created_at=? WHERE id=?",
          Timestamp.from(start.plusSeconds(86400)),
          outside.id());
      jdbc.update(
          "UPDATE trip_participation SET joined_at=?,ended_at=?,end_reason=1 WHERE trip_id=? AND kind=2",
          Timestamp.from(start.plusMillis(2500)),
          Timestamp.from(start.plusSeconds(3)),
          first.id());
      jdbc.update(
          "DELETE FROM current_participation WHERE trip_id=? AND user_id=?", first.id(), member.id);
      jdbc.update(
          "INSERT INTO trip_report_fact(trip_id,first_reported_at) VALUES(?,?)",
          first.id(),
          Timestamp.from(start.plusSeconds(4)));
      jdbc.update(
          "INSERT INTO trip_application(trip_id,user_id,status,created_at,resolved_at) VALUES(?,?,2,?,?)",
          first.id(),
          member.id,
          Timestamp.from(start.plusSeconds(5)),
          Timestamp.from(start.plusSeconds(6)));
      Long reentry =
          jdbc.queryForObject(
              "SELECT MAX(id) FROM trip_application WHERE trip_id=? AND user_id=?",
              Long.class,
              first.id(),
              member.id);
      jdbc.update(
          "INSERT INTO trip_participation(trip_id,user_id,application_id,kind,joined_at,ended_at,end_reason) VALUES(?,?,?,2,?,?,1)",
          first.id(),
          member.id,
          reentry,
          Timestamp.from(start.plusSeconds(6)),
          Timestamp.from(start.plusSeconds(7)));
      var result =
          operator.get("/admin/statistics?fromDate=2010-01-02&toDate=2010-01-02").expect(200);
      assertThat(result.path("published").asLong()).isEqualTo(2);
      assertThat(result.path("withApplications").asLong()).isEqualTo(2);
      assertThat(result.path("everConfirmed").asLong()).isEqualTo(1);
      assertThat(result.path("expired").asLong()).isEqualTo(2);
      assertThat(result.path("cancelled").asLong()).isZero();
      assertThat(result.path("medianFirstConfirmationSeconds").asDouble()).isEqualTo(2.5);
      assertThat(result.path("repeatUserRate").asDouble()).isEqualTo(0.5);
      assertThat(result.path("reportedTripRate").asDouble()).isEqualTo(0.5);
    }
  }

  @Test
  void placeRenameAndDisablePreservePublishedSnapshotsAndDraftCannotPublishDisabledSelection()
      throws Exception {
    try (var admin = user();
        var owner = user()) {
      grant(admin, "PLACE_MANAGE");
      String old = "snapshot-" + UUID.randomUUID();
      String id =
          admin
              .write("POST", "/admin/places", Map.of("name", old))
              .expect(201)
              .path("placeId")
              .asText();
      var fields = new java.util.HashMap<String, Object>();
      Instant start = clock.instant().plusSeconds(30L * 86400);
      fields.put("origin", Map.of("placeId", id));
      fields.put("destination", Map.of("text", "destination"));
      fields.put("timeMode", "WINDOW");
      fields.put("departureStart", start.toString());
      fields.put("departureEnd", start.plusSeconds(1800).toString());
      fields.put("travelMode", "TAXI");
      fields.put("desiredCompanions", 2);
      String trip = owner.write("POST", "/trips", fields).expect(201).path("tripId").asText();
      String draft =
          owner
              .write("POST", "/trip-drafts", Map.of("fields", fields))
              .expect(201)
              .path("draftId")
              .asText();
      admin
          .write("PATCH", "/admin/places/" + id, Map.of("name", old + " renamed", "enabled", false))
          .expect(200);
      owner
          .write(
              "PATCH",
              "/trips/" + trip,
              Map.of("version", "1", "origin", Map.of("placeId", id), "notes", "preserved"))
          .expect(200);
      assertThat(jdbc.queryForObject("SELECT origin_text FROM trip WHERE id=?", String.class, trip))
          .isEqualTo(old);
      assertThat(
              jdbc.queryForObject("SELECT origin_place_id FROM trip WHERE id=?", Long.class, trip))
          .isEqualTo(Long.parseLong(id));
      owner
          .write(
              "PATCH",
              "/trip-drafts/" + draft,
              Map.of("version", "1", "fields", Map.of("notes", "still editable")))
          .expect(200);
      owner
          .write("POST", "/trip-drafts/" + draft + "/publish", Map.of("version", "2"))
          .error(400, "VALIDATION_FAILED");
      assertThat(
              owner
                  .get("/trip-drafts/" + draft)
                  .expect(200)
                  .path("fields")
                  .path("origin")
                  .path("placeId")
                  .asText())
          .isEqualTo(id);
      owner.write("POST", "/trips", fields).error(400, "VALIDATION_FAILED");
      var catalog =
          owner
              .get(
                  "/places?q="
                      + java.net.URLEncoder.encode(old, java.nio.charset.StandardCharsets.UTF_8))
              .expect(200);
      assertThat(catalog.path("items").size()).isZero();
    }
  }

  @Test
  void concurrentNormalizedNamesHaveExactlyOneWinnerAndCursorCannotCrossFiltersOrAccounts()
      throws Exception {
    try (var first = user();
        var second = user()) {
      grant(first, "PLACE_MANAGE");
      grant(second, "PLACE_MANAGE");
      String name = "race-" + UUID.randomUUID();
      var gate = new java.util.concurrent.CountDownLatch(1);
      try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
        var one =
            pool.submit(
                () -> {
                  gate.await();
                  return first.write("POST", "/admin/places", Map.of("name", name)).status();
                });
        var two =
            pool.submit(
                () -> {
                  gate.await();
                  return second
                      .write(
                          "POST",
                          "/admin/places",
                          Map.of("name", "  " + name.toUpperCase(java.util.Locale.ROOT) + "  "))
                      .status();
                });
        gate.countDown();
        assertThat(
                java.util.List.of(
                    one.get(15, java.util.concurrent.TimeUnit.SECONDS),
                    two.get(15, java.util.concurrent.TimeUnit.SECONDS)))
            .containsExactlyInAnyOrder(201, 409);
      }
      first.write("POST", "/admin/places", Map.of("name", name + "extra")).expect(201);
      String cursor = first.get("/admin/places?limit=1").expect(200).path("nextCursor").asText();
      String encoded = java.net.URLEncoder.encode(cursor, java.nio.charset.StandardCharsets.UTF_8);
      second.get("/admin/places?limit=1&cursor=" + encoded).error(400, "VALIDATION_FAILED");
      first
          .get("/admin/places?limit=1&enabled=false&cursor=" + encoded)
          .error(400, "VALIDATION_FAILED");
      first.get("/admin/places?limit=1&cursor=" + encoded).expect(200);
    }
  }

  @Test
  void evenMedianUsesHistoricalRecordsCancelledNeverCountsAsExpiredAndRoleIsLive()
      throws Exception {
    try (var operator = user();
        var owner = user();
        var member = user()) {
      operator(operator);
      var one = publish(owner, 2);
      var two = publish(owner, 2);
      join(owner, member, one);
      join(owner, member, two);
      Instant start = Instant.parse("2011-02-02T16:00:00Z");
      jdbc.update(
          "UPDATE trip SET created_at=?,departure_start=?,departure_end=? WHERE id IN (?,?)",
          Timestamp.from(start),
          Timestamp.from(start.plusSeconds(10)),
          Timestamp.from(start.plusSeconds(20)),
          one.id(),
          two.id());
      jdbc.update(
          "UPDATE trip_participation SET joined_at=? WHERE trip_id=? AND kind=2",
          Timestamp.from(start.plusSeconds(1)),
          one.id());
      jdbc.update(
          "UPDATE trip_participation SET joined_at=? WHERE trip_id=? AND kind=2",
          Timestamp.from(start.plusSeconds(4)),
          two.id());
      jdbc.update(
          "UPDATE trip SET status=2,ended_at=? WHERE id=?",
          Timestamp.from(start.plusSeconds(30)),
          one.id());
      var result =
          operator.get("/admin/statistics?fromDate=2011-02-03&toDate=2011-02-03").expect(200);
      assertThat(result.path("published").asLong()).isEqualTo(2);
      assertThat(result.path("everConfirmed").asLong()).isEqualTo(2);
      assertThat(result.path("cancelled").asLong()).isEqualTo(1);
      assertThat(result.path("expired").asLong()).isEqualTo(1);
      assertThat(result.path("medianFirstConfirmationSeconds").asDouble()).isEqualTo(2.5);
      assertThat(result.path("repeatUserRate").asDouble()).isEqualTo(1);
      assertThat(result.path("reportedTripRate").asDouble()).isZero();
      jdbc.update(
          "DELETE ur FROM user_role ur JOIN role r ON r.id=ur.role_id WHERE ur.user_id=? AND r.code='operator'",
          operator.id);
      operator
          .get("/admin/statistics?fromDate=2011-02-03&toDate=2011-02-03")
          .error(403, "FORBIDDEN");
    }
  }

  private void operator(Session user) {
    jdbc.update(
        "INSERT IGNORE INTO user_role(user_id,role_id) SELECT ?,id FROM role WHERE code='operator'",
        user.id);
  }

  private void grant(Session user, String code) {
    String role = "test-place-" + user.id;
    jdbc.update("INSERT INTO role(code) VALUES(?)", role);
    jdbc.update(
        "INSERT INTO user_role(user_id,role_id) SELECT ?,id FROM role WHERE code=?", user.id, role);
    jdbc.update(
        "INSERT INTO role_permission(role_id,permission_id) SELECT r.id,p.id FROM role r JOIN permission p ON p.code=? WHERE r.code=?",
        code,
        role);
  }

  private long count(String sql, long id) {
    return jdbc.queryForObject(sql, Long.class, id);
  }
}
