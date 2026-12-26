package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;

import com.waygo.support.Issue5IntegrationSupport;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** #15: function permission and current case assignment are independent boundaries. */
class ReportAdministrationIT extends Issue5IntegrationSupport {
  @Test
  void queueAndAssignmentNeverGrantEvidenceAccessAndReassignmentRevokesOldHandler()
      throws Exception {
    try (var reporter = user();
        var queue = user();
        var assigner = user();
        var first = user();
        var second = user()) {
      grant(queue, "REPORT_QUEUE_READ");
      grant(assigner, "REPORT_ASSIGN");
      grant(first, "REPORT_HANDLE");
      grant(second, "REPORT_HANDLE");
      assertThat(items(assigner.get("/admin/report-handlers").expect(200)))
          .extracting(item -> item.path("userId").asText())
          .contains(first.id, second.id);
      assertThat(assigner.get("/me").expect(200).path("permissions").toString())
          .contains("REPORT_ASSIGN");
      String id = feedback(reporter);
      reporter.get("/admin/reports").error(403, "FORBIDDEN");
      reporter.get("/admin/report-handlers").error(403, "FORBIDDEN");
      var row = queue.get("/admin/reports?unassigned=true").expect(200).path("items").get(0);
      assertThat(row.properties())
          .extracting(Map.Entry::getKey)
          .containsExactlyInAnyOrder("reportId", "targetKind", "status", "assigneeId", "createdAt");
      queue.get("/admin/reports/" + id).error(403, "FORBIDDEN");
      first.get("/admin/reports/" + id).error(404, "NOT_FOUND");
      assigner
          .write("PUT", "/admin/reports/" + id + "/assignee", Map.of("adminId", reporter.id))
          .error(400, "VALIDATION_FAILED");
      assigner
          .write("PUT", "/admin/reports/" + id + "/assignee", Map.of("adminId", first.id))
          .expect(200);
      assigner
          .write("PUT", "/admin/reports/" + id + "/assignee", Map.of("adminId", first.id))
          .expect(200);
      assertThat(actionCount(id, "ASSIGN")).isEqualTo(1);
      assigner.get("/admin/reports/" + id).error(403, "FORBIDDEN");
      assertThat(first.get("/admin/reports/" + id).expect(200).path("reason").asText())
          .isEqualTo("private-report-reason");
      assertThat(actionCount(id, "READ_EVIDENCE")).isEqualTo(1);
      assigner
          .write("PUT", "/admin/reports/" + id + "/assignee", Map.of("adminId", second.id))
          .expect(200);
      first.get("/admin/reports/" + id).error(404, "NOT_FOUND");
      first
          .write("POST", "/admin/reports/" + id + "/actions", Map.of("action", "START"))
          .error(404, "NOT_FOUND");
      second.get("/admin/reports/" + id).expect(200);
      assertThat(actionCount(id, "REASSIGN")).isEqualTo(1);
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM report_access WHERE report_id=?", Integer.class, id))
          .isEqualTo(1);
    }
  }

  @Test
  void stateChangesAreIdempotentAndBothNotifyWithoutLeakingInternalNotes() throws Exception {
    try (var reporter = user();
        var handler = user()) {
      grant(handler, "REPORT_ASSIGN", "REPORT_HANDLE");
      String id = feedback(reporter);
      handler
          .write("PUT", "/admin/reports/" + id + "/assignee", Map.of("adminId", handler.id))
          .expect(200);
      String path = "/admin/reports/" + id + "/actions";
      handler
          .write("POST", path, Map.of("action", "CLOSE", "publicResult", "done"))
          .error(409, "STATE_CHANGED");
      String startKey = UUID.randomUUID().toString();
      var startBody = Map.of("action", "START", "internalNote", "internal-secret-start");
      var start = handler.write("POST", path, startBody, startKey).expect(200);
      assertThat(start.path("status").asText()).isEqualTo("PROCESSING");
      assertThat(handler.write("POST", path, startBody, startKey).expect(200)).isEqualTo(start);
      handler.write("POST", path, startBody).error(409, "STATE_CHANGED");
      handler
          .write("POST", path, Map.of("action", "START", "internalNote", "changed"), startKey)
          .error(409, "IDEMPOTENCY_CONFLICT");
      handler
          .write("POST", path, Map.of("action", "CLOSE", "publicResult", " \n"))
          .error(400, "VALIDATION_FAILED");
      String closeKey = UUID.randomUUID().toString();
      var closeBody =
          Map.of(
              "action",
              "CLOSE",
              "publicResult",
              " 已完成核查 ",
              "internalNote",
              "internal-secret-close");
      var closed = handler.write("POST", path, closeBody, closeKey).expect(200);
      assertThat(handler.write("POST", path, closeBody, closeKey).expect(200)).isEqualTo(closed);
      assertThat(closed.path("publicResult").asText()).isEqualTo("已完成核查");
      assertThat(actionCount(id, "START")).isEqualTo(1);
      assertThat(actionCount(id, "CLOSE")).isEqualTo(1);
      var publicCase = reporter.get("/me/reports/" + id).expect(200);
      assertThat(publicCase.path("status").asText()).isEqualTo("CLOSED");
      assertThat(publicCase.toString()).doesNotContain("internal-secret", "private-report-reason");
      var notices =
          items(reporter.get("/notifications").expect(200)).stream()
              .filter(item -> item.path("reportId").asText().equals(id))
              .toList();
      assertThat(notices)
          .hasSize(2)
          .allSatisfy(
              item -> {
                assertThat(item.path("kind").asText()).isEqualTo("REPORT_UPDATED");
                assertThat(item.toString())
                    .doesNotContain("internal-secret", "已完成核查", "private-report-reason");
              });
      handler
          .write("PUT", "/admin/reports/" + id + "/assignee", Map.of("adminId", handler.id))
          .error(409, "STATE_CHANGED");
    }
  }

  @Test
  void evidenceAuditFailureReturnsNoEvidenceAndAssignmentAuditFailureRollsBack() throws Exception {
    try (var reporter = user();
        var handler = user()) {
      grant(handler, "REPORT_ASSIGN", "REPORT_HANDLE");
      String id = feedback(reporter);
      jdbc.execute(
          "CREATE TRIGGER issue15_fail_audit BEFORE INSERT ON admin_audit FOR EACH ROW"
              + " SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected audit failure'");
      try {
        handler
            .write("PUT", "/admin/reports/" + id + "/assignee", Map.of("adminId", handler.id))
            .error(500, "INTERNAL_ERROR");
        assertThat(
                jdbc.queryForObject(
                    "SELECT COUNT(*) FROM report_access WHERE report_id=?", Integer.class, id))
            .isZero();
        assertThat(actionCount(id, "ASSIGN")).isZero();
      } finally {
        jdbc.execute("DROP TRIGGER issue15_fail_audit");
      }
      handler
          .write("PUT", "/admin/reports/" + id + "/assignee", Map.of("adminId", handler.id))
          .expect(200);
      jdbc.execute(
          "CREATE TRIGGER issue15_fail_read BEFORE INSERT ON admin_audit FOR EACH ROW"
              + " SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected read audit failure'");
      try {
        var error = handler.get("/admin/reports/" + id);
        error.error(500, "INTERNAL_ERROR");
        assertThat(error.body().toString()).doesNotContain("private-report-reason");
        assertThat(actionCount(id, "READ_EVIDENCE")).isZero();
      } finally {
        jdbc.execute("DROP TRIGGER issue15_fail_read");
      }
    }
  }

  private int actionCount(String id, String action) {
    return jdbc.queryForObject(
        "SELECT COUNT(*) FROM report_action WHERE report_id=? AND action_code=?",
        Integer.class,
        id,
        action);
  }

  @Test
  void queueFiltersAndHandlerCandidatesArePagedAndBoundToActorAndFilters() throws Exception {
    try (var reporter = user();
        var assigner = user();
        var first = user();
        var second = user()) {
      grant(assigner, "REPORT_QUEUE_READ", "REPORT_ASSIGN");
      grant(first, "REPORT_HANDLE");
      grant(second, "REPORT_HANDLE");
      String old = feedback(reporter);
      String recent = feedback(reporter);
      var page = assigner.get("/admin/reports?limit=1").expect(200);
      assertThat(page.path("items").get(0).path("reportId").asText()).isEqualTo(recent);
      String cursor = page.required("nextCursor").asText();
      var next = assigner.get("/admin/reports?limit=1&cursor=" + cursor).expect(200);
      assertThat(next.path("items").get(0).path("reportId").asText()).isEqualTo(old);
      assigner
          .get("/admin/reports?limit=1&status=PENDING&cursor=" + cursor)
          .error(400, "VALIDATION_FAILED");
      assigner
          .get("/admin/reports?assigneeId=" + first.id + "&unassigned=false")
          .error(400, "VALIDATION_FAILED");
      assigner
          .write("PUT", "/admin/reports/" + old + "/assignee", Map.of("adminId", first.id))
          .expect(200);
      assertThat(items(assigner.get("/admin/reports?assigneeId=" + first.id).expect(200)))
          .extracting(item -> item.path("reportId").asText())
          .containsExactly(old);
      assertThat(items(assigner.get("/admin/reports?unassigned=true").expect(200)))
          .extracting(item -> item.path("reportId").asText())
          .doesNotContain(old)
          .contains(recent);
      var handlers = assigner.get("/admin/report-handlers?limit=1").expect(200);
      var candidate = handlers.path("items").get(0);
      assertThat(candidate.properties())
          .extracting(Map.Entry::getKey)
          .containsExactlyInAnyOrder("userId", "nickname");
      String handlerCursor = handlers.required("nextCursor").asText();
      assertThat(handlerCursor).isNotEqualTo("null");
      var more = assigner.get("/admin/report-handlers?limit=1&cursor=" + handlerCursor).expect(200);
      assertThat(Long.parseLong(more.path("items").get(0).path("userId").asText()))
          .isGreaterThan(Long.parseLong(candidate.path("userId").asText()));
      first.get("/admin/report-handlers").error(403, "FORBIDDEN");
      for (String query :
          new String[] {
            "limit=0", "limit=101", "status=UNKNOWN", "cursor=broken", "unassigned=invalid"
          }) assigner.get("/admin/reports?" + query).error(400, "VALIDATION_FAILED");
    }
  }

  @Test
  void notificationFailureRollsBackStateActionAndAuditAndKeyCanRetry() throws Exception {
    try (var reporter = user();
        var handler = user()) {
      grant(handler, "REPORT_ASSIGN", "REPORT_HANDLE");
      String id = feedback(reporter);
      handler
          .write("PUT", "/admin/reports/" + id + "/assignee", Map.of("adminId", handler.id))
          .expect(200);
      String key = UUID.randomUUID().toString();
      String path = "/admin/reports/" + id + "/actions";
      Integer audits =
          jdbc.queryForObject(
              "SELECT COUNT(*) FROM admin_audit WHERE object_kind='REPORT' AND object_id=?",
              Integer.class,
              id);
      jdbc.execute(
          "CREATE TRIGGER issue15_fail_notice BEFORE INSERT ON notification FOR EACH ROW"
              + " SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected report notification failure'");
      try {
        handler.write("POST", path, Map.of("action", "START"), key).error(500, "INTERNAL_ERROR");
      } finally {
        jdbc.execute("DROP TRIGGER issue15_fail_notice");
      }
      assertThat(reporter.get("/me/reports/" + id).expect(200).path("status").asText())
          .isEqualTo("PENDING");
      assertThat(actionCount(id, "START")).isZero();
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM admin_audit WHERE object_kind='REPORT' AND object_id=?",
                  Integer.class,
                  id))
          .isEqualTo(audits);
      handler.write("POST", path, Map.of("action", "START"), key).expect(200);
      assertThat(actionCount(id, "START")).isEqualTo(1);
    }
  }

  private String feedback(Session actor) throws Exception {
    return actor
        .write(
            "POST", "/reports", Map.of("targetKind", "FEEDBACK", "reason", "private-report-reason"))
        .expect(201)
        .required("reportId")
        .asText();
  }

  @Test
  void reassignAndStartSerializeAndOldHandlerCannotOperateAfterCommit() throws Exception {
    try (var reporter = user();
        var assigner = user();
        var old = user();
        var replacement = user()) {
      grant(assigner, "REPORT_ASSIGN");
      grant(old, "REPORT_HANDLE");
      grant(replacement, "REPORT_HANDLE");
      String id = feedback(reporter);
      assigner
          .write("PUT", "/admin/reports/" + id + "/assignee", Map.of("adminId", old.id))
          .expect(200);
      var outcomes =
          race(
              () ->
                  assigner
                      .write(
                          "PUT",
                          "/admin/reports/" + id + "/assignee",
                          Map.of("adminId", replacement.id))
                      .expect(200),
              () -> {
                var reply =
                    old.write(
                        "POST", "/admin/reports/" + id + "/actions", Map.of("action", "START"));
                if (reply.status() == 200) return reply.expect(200);
                reply.error(404, "NOT_FOUND");
                return reply.body();
              });
      boolean started = outcomes.get(1).path("status").asText().equals("PROCESSING");
      old.get("/admin/reports/" + id).error(404, "NOT_FOUND");
      old.write("POST", "/admin/reports/" + id + "/actions", Map.of("action", "START"))
          .error(404, "NOT_FOUND");
      assertThat(replacement.get("/admin/reports/" + id).expect(200).path("status").asText())
          .isEqualTo(started ? "PROCESSING" : "PENDING");
      assertThat(actionCount(id, "START")).isEqualTo(started ? 1 : 0);
      assertThat(
              jdbc.queryForObject(
                  "SELECT admin_id FROM report_access WHERE report_id=?", String.class, id))
          .isEqualTo(replacement.id);
    }
  }

  private void grant(Session actor, String... permissions) {
    String role = "issue15-" + UUID.randomUUID();
    jdbc.update("INSERT INTO role(code) VALUES(?)", role);
    Long roleId = jdbc.queryForObject("SELECT id FROM role WHERE code=?", Long.class, role);
    jdbc.update("INSERT INTO user_role(user_id,role_id) VALUES(?,?)", actor.id, roleId);
    for (String permission : permissions)
      jdbc.update(
          "INSERT INTO role_permission(role_id,permission_id) SELECT ?,id FROM permission WHERE code=?",
          roleId,
          permission);
  }
}
