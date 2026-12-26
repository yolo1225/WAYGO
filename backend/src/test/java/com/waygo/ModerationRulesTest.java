package com.waygo;

import static org.assertj.core.api.Assertions.*;

import com.waygo.operations.domain.ModerationRules;
import com.waygo.platform.exception.ApiError;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class ModerationRulesTest {
  private static final ObjectMapper JSON = new ObjectMapper();

  @Test
  void accountChangeValidatesStatusAndTrimsUnicodeWhitespaceBeforeCountingCodePoints() {
    var input =
        ModerationRules.account(
            JSON.valueToTree(
                Map.of("status", "DISABLED", "reason", "  " + "😀".repeat(1000) + " \n")));
    assertThat(input.status()).isEqualTo("DISABLED");
    assertThat(input.state()).isEqualTo(2);
    assertThat(input.reason()).isEqualTo("😀".repeat(1000));
    assertThat(
            ModerationRules.account(JSON.valueToTree(Map.of("status", "ACTIVE", "reason", "恢复")))
                .state())
        .isEqualTo(1);
    for (String reason : new String[] {"", " \n  ", "😀".repeat(1001)})
      invalid(
          () ->
              ModerationRules.account(
                  JSON.valueToTree(Map.of("status", "DISABLED", "reason", reason))));
    invalid(
        () ->
            ModerationRules.account(JSON.valueToTree(Map.of("status", "OTHER", "reason", "why"))));
    invalid(
        () -> ModerationRules.account(JSON.valueToTree(Map.of("status", "ACTIVE", "reason", 42))));
    invalid(() -> ModerationRules.account(JSON.nullNode()));
  }

  @Test
  void cancelRequiresLiteralBooleanTrueAndValidReasonWithoutCoercion() {
    assertThat(
            ModerationRules.cancellation(
                    JSON.valueToTree(Map.of("confirmed", true, "reason", "  核查后取消  ")))
                .reason())
        .isEqualTo("核查后取消");
    for (Object confirmation : new Object[] {false, "true", 1})
      invalid(
          () ->
              ModerationRules.cancellation(
                  JSON.valueToTree(Map.of("confirmed", confirmation, "reason", "why"))));
    invalid(() -> ModerationRules.cancellation(JSON.valueToTree(Map.of("reason", "why"))));
    invalid(() -> ModerationRules.cancellation(JSON.valueToTree(Map.of("confirmed", true))));
    invalid(
        () ->
            ModerationRules.cancellation(
                JSON.valueToTree(Map.of("confirmed", true, "reason", "  "))));
    invalid(
        () ->
            ModerationRules.cancellation(
                JSON.valueToTree(Map.of("confirmed", true, "reason", "a".repeat(1001)))));
  }

  private static void invalid(Runnable operation) {
    assertThatThrownBy(operation::run)
        .isInstanceOfSatisfying(
            ApiError.class,
            error -> {
              assertThat(error.status()).isEqualTo(400);
              assertThat(error.code()).isEqualTo("VALIDATION_FAILED");
            });
  }
}
