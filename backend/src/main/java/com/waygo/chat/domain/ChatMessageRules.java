package com.waygo.chat.domain;

import java.nio.charset.StandardCharsets;

public final class ChatMessageRules {
  public static final int MAX_TEXT_CODE_POINTS = 2000;
  public static final int MAX_CLIENT_ID_BYTES = 64;
  public static final int MAX_PAGE_SIZE = 100;

  private ChatMessageRules() {}

  public static boolean valid(String clientId, String text) {
    return clientId != null
        && !clientId.isBlank()
        && clientId.getBytes(StandardCharsets.UTF_8).length <= MAX_CLIENT_ID_BYTES
        && text != null
        && !text.isBlank()
        && text.codePointCount(0, text.length()) <= MAX_TEXT_CODE_POINTS;
  }

  public static void validatePage(Long before, Long after, int limit) {
    if (before != null && after != null)
      throw new IllegalArgumentException("beforeSeq 与 afterSeq 不能同时使用");
    if (limit <= 0 || limit > MAX_PAGE_SIZE)
      throw new IllegalArgumentException("limit 必须介于 1 和 100 之间");
    if ((before != null && before < 1) || (after != null && after < 0))
      throw new IllegalArgumentException("消息序号无效");
  }
}
