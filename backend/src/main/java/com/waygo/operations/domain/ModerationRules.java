package com.waygo.operations.domain;

import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import tools.jackson.databind.JsonNode;

/** Shared validation for #16 operations; authorization and state transitions belong to services. */
public final class ModerationRules {
  private static final int ACTIVE = 1;
  private static final int DISABLED = 2;
  private static final int MAX_REASON = 1000;

  private ModerationRules() {}

  public record AccountChange(String status, int state, String reason) {}

  public record Cancellation(String reason) {}

  public static AccountChange account(JsonNode body) {
    if (body == null || !body.isObject() || !body.path("status").isString()) throw invalid();
    String status = body.path("status").asText();
    int state =
        switch (status) {
          case "ACTIVE" -> ACTIVE;
          case "DISABLED" -> DISABLED;
          default -> throw invalid();
        };
    return new AccountChange(status, state, reason(body));
  }

  public static Cancellation cancellation(JsonNode body) {
    if (body == null
        || !body.isObject()
        || !body.path("confirmed").isBoolean()
        || !body.path("confirmed").asBoolean()) throw invalid();
    return new Cancellation(reason(body));
  }

  private static String reason(JsonNode body) {
    if (!body.path("reason").isString()) throw invalid();
    String text = body.path("reason").asText();
    int start = 0, end = text.length();
    while (start < end && whitespace(text.codePointAt(start)))
      start += Character.charCount(text.codePointAt(start));
    while (end > start && whitespace(text.codePointBefore(end)))
      end -= Character.charCount(text.codePointBefore(end));
    String reason = text.substring(start, end);
    if (reason.isEmpty() || reason.codePointCount(0, reason.length()) > MAX_REASON) throw invalid();
    return reason;
  }

  private static boolean whitespace(int codePoint) {
    return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
  }

  private static ApiError invalid() {
    return new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "请确认操作并填写 1–1000 字的有效理由");
  }
}
