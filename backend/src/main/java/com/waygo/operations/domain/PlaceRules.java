package com.waygo.operations.domain;

import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import java.util.Locale;

public final class PlaceRules {
  private static final int MAX_NAME = 120;

  private PlaceRules() {}

  public static String name(String value) {
    if (value == null) throw invalid();
    String normalized = value.replaceAll("[\\p{javaWhitespace}\\p{Z}]+", " ").strip();
    if (normalized.isEmpty() || normalized.codePointCount(0, normalized.length()) > MAX_NAME)
      throw invalid();
    return normalized;
  }

  public static String search(String value) {
    return name(value).toLowerCase(Locale.ROOT);
  }

  private static ApiError invalid() {
    return new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "地点名称须为 1–120 字");
  }
}
