package com.waygo.chat.domain;

import java.util.Arrays;

public final class IdempotencyRules {
  private IdempotencyRules() {}

  public static boolean sameRequest(byte[] storedDigest, byte[] requestDigest) {
    return storedDigest != null
        && requestDigest != null
        && Arrays.equals(storedDigest, requestDigest);
  }
}
