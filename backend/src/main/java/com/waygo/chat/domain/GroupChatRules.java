package com.waygo.chat.domain;

import java.time.Instant;

public final class GroupChatRules {
  private static final int MINIMUM_MEMBERS = 3;

  private GroupChatRules() {}

  public static boolean canSend(
      int memberCount, boolean cancelled, Instant now, Instant archiveAt) {
    return memberCount >= MINIMUM_MEMBERS
        && !cancelled
        && (archiveAt == null || now.isBefore(archiveAt));
  }
}
