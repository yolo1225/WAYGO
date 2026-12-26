package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;

import com.waygo.support.Issue5IntegrationSupport;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * A separate disposable database makes the last-manager invariant independent of other fixtures.
 */
class LastActiveManagerIT extends Issue5IntegrationSupport {
  @Test
  void concurrentMutualDisableCannotRemoveAllActiveManagers() throws Exception {
    try (var first = user();
        var second = user()) {
      for (Session actor : new Session[] {first, second})
        jdbc.update(
            "INSERT INTO user_role(user_id,role_id) SELECT ?,id FROM role WHERE code='operator'",
            actor.id);
      first
          .write(
              "PUT",
              "/admin/users/" + first.id + "/status",
              Map.of("status", "DISABLED", "reason", "self disable"))
          .error(400, "VALIDATION_FAILED");
      var results = race(() -> attempt(first, second), () -> attempt(second, first));
      assertThat(results)
          .filteredOn(node -> node.path("status").asText().equals("DISABLED"))
          .hasSize(1);
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(DISTINCT a.id) FROM user_account a JOIN user_role ur ON ur.user_id=a.id"
                      + " JOIN role_permission rp ON rp.role_id=ur.role_id JOIN permission p ON p.id=rp.permission_id"
                      + " WHERE a.status=1 AND p.code='USER_MANAGE'",
                  Integer.class))
          .isEqualTo(1);
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM admin_audit WHERE object_kind='USER'", Integer.class))
          .isEqualTo(1);
    }
  }

  private tools.jackson.databind.JsonNode attempt(Session actor, Session target) throws Exception {
    var reply =
        actor.write(
            "PUT",
            "/admin/users/" + target.id + "/status",
            Map.of("status", "DISABLED", "reason", "concurrent manager disable"));
    if (reply.status() == 200) return reply.expect(200);
    assertThat(reply.status()).isIn(401, 403, 409);
    if (reply.status() == 401) reply.error(401, "AUTH_REQUIRED");
    else if (reply.status() == 403) reply.error(403, "FORBIDDEN");
    else reply.error(409, "STATE_CHANGED");
    return reply.body();
  }
}
