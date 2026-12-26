package com.waygo.operations.domain;

import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import java.util.Set;
import tools.jackson.databind.JsonNode;

public final class ReportRules {
  private static final int MAX_REASON_LENGTH = 1000;
  private static final int USER = 1;
  private static final int TRIP = 2;
  private static final int MESSAGE = 3;
  private static final int FEEDBACK = 4;
  private static final Set<String> FIELDS = Set.of("targetKind", "targetId", "reason");

  private ReportRules() {}

  public record Input(String targetKind, int kindCode, Long targetId, String reason) {}

  public static Input parse(JsonNode body) {
    if (body == null
        || !body.isObject()
        || !body.path("targetKind").isString()
        || !body.path("reason").isString()) throw invalid();
    String kind = body.path("targetKind").asText();
    int code =
        switch (kind) {
          case "USER" -> USER;
          case "TRIP" -> TRIP;
          case "MESSAGE" -> MESSAGE;
          case "FEEDBACK" -> FEEDBACK;
          default -> throw invalid();
        };
    String reason = trim(body.path("reason").asText());
    if (reason.isEmpty() || reason.codePointCount(0, reason.length()) > MAX_REASON_LENGTH)
      throw invalid();
    for (var field : body.properties()) if (!FIELDS.contains(field.getKey())) throw invalid();
    Long target = null;
    if (code == FEEDBACK) {
      if (body.has("targetId")) throw invalid();
    } else {
      if (!body.path("targetId").isString()) throw invalid();
      target = positiveId(body.path("targetId").asText());
    }
    return new Input(kind, code, target, reason);
  }

  public static long positiveId(String value) {
    try {
      if (value == null || !value.matches("[1-9][0-9]*")) throw invalid();
      return Long.parseLong(value);
    } catch (NumberFormatException error) {
      throw invalid();
    }
  }

  private static String trim(String value) {
    int start = 0;
    int end = value.length();
    while (start < end && blank(value.codePointAt(start)))
      start += Character.charCount(value.codePointAt(start));
    while (end > start && blank(value.codePointBefore(end)))
      end -= Character.charCount(value.codePointBefore(end));
    return value.substring(start, end);
  }

  private static boolean blank(int codePoint) {
    return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
  }

  public static ApiError invalid() {
    return new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "举报目标或原因无效，请填写 1–1000 字说明");
  }
}
