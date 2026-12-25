package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;

import com.waygo.chat.domain.GroupChatRules;
import com.waygo.chat.domain.IdempotencyRules;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ChatPermissionAndIdempotencyRulesTest {
  private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");

  @Test
  void groupNeedsThreeMembersAndIsReadOnlyAtArchiveBoundary() {
    Instant archive = NOW.plusSeconds(60);
    assertThat(GroupChatRules.canSend(2, false, NOW, archive)).isFalse();
    assertThat(GroupChatRules.canSend(3, false, NOW, archive)).isTrue();
    assertThat(GroupChatRules.canSend(3, true, NOW, archive)).isFalse();
    assertThat(GroupChatRules.canSend(3, false, archive, archive)).isFalse();
  }

  @Test
  void idempotencyRequiresEqualRequestDigest() {
    byte[] digest = "same request".getBytes(StandardCharsets.UTF_8);
    assertThat(IdempotencyRules.sameRequest(digest, digest.clone())).isTrue();
    assertThat(IdempotencyRules.sameRequest(digest, "changed".getBytes(StandardCharsets.UTF_8)))
        .isFalse();
    assertThat(IdempotencyRules.sameRequest(null, digest)).isFalse();
  }
}
