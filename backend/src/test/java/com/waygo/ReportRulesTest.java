package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.waygo.operations.domain.ReportRules;
import com.waygo.platform.exception.ApiError;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class ReportRulesTest {
  private static final ObjectMapper JSON = new ObjectMapper();

  @Test
  void reasonIsTrimmedAndCountedAsUnicodeCodePoints() {
    var value =
        ReportRules.parse(
            JSON.valueToTree(
                Map.of(
                    "targetKind",
                    "FEEDBACK",
                    "reason",
                    "\u2003\u00a0" + "😀".repeat(1000) + "\n")));
    assertThat(value.reason()).isEqualTo("😀".repeat(1000));
    for (String reason : new String[] {"", "\u2003\u00a0\n", "😀".repeat(1001)})
      invalid(
          () ->
              ReportRules.parse(
                  JSON.valueToTree(Map.of("targetKind", "FEEDBACK", "reason", reason))));
  }

  @Test
  void targetKindAndIdentifierShapeAreStrict() {
    for (String kind : new String[] {"USER", "TRIP", "MESSAGE"}) {
      var value =
          ReportRules.parse(
              JSON.valueToTree(Map.of("targetKind", kind, "targetId", "17", "reason", "why")));
      assertThat(value.targetId()).isEqualTo(17L);
      invalid(
          () -> ReportRules.parse(JSON.valueToTree(Map.of("targetKind", kind, "reason", "why"))));
      for (String id : new String[] {"0", "-1", "1.1", "abc", "9223372036854775808"})
        invalid(
            () ->
                ReportRules.parse(
                    JSON.valueToTree(Map.of("targetKind", kind, "targetId", id, "reason", "why"))));
    }
    invalid(
        () ->
            ReportRules.parse(
                JSON.readTree(
                    "{\"targetKind\":\"FEEDBACK\",\"targetId\":null,\"reason\":\"why\"}")));
    invalid(
        () -> ReportRules.parse(JSON.valueToTree(Map.of("targetKind", "OTHER", "reason", "why"))));
    invalid(() -> ReportRules.parse(JSON.readTree("{\"targetKind\":\"FEEDBACK\",\"reason\":42}")));
    invalid(() -> ReportRules.parse(JSON.nullNode()));
  }

  private static void invalid(Runnable action) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            ApiError.class, error -> assertThat(error.code()).isEqualTo("VALIDATION_FAILED"));
  }
}
