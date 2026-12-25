package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.waygo.chat.domain.ChatMessageRules;
import com.waygo.relation.domain.DirectAllowanceRules;
import org.junit.jupiter.api.Test;

class ChatRulesTest {
  @Test
  void messageBoundariesUseCodePointsAndUtf8Bytes() {
    assertThat(ChatMessageRules.valid("x", "好".repeat(2000))).isTrue();
    assertThat(ChatMessageRules.valid("x", "好".repeat(2001))).isFalse();
    assertThat(ChatMessageRules.valid("界".repeat(21), "ok")).isTrue();
    assertThat(ChatMessageRules.valid("界".repeat(22), "ok")).isFalse();
  }

  @Test
  void pageCursorsAreMutuallyExclusiveAndLimitIsPositive() {
    assertThatThrownBy(() -> ChatMessageRules.validatePage(1L, 2L, 20))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> ChatMessageRules.validatePage(null, null, 0))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void allowanceIsIndependentUnlessUsersAreMutual() {
    assertThat(DirectAllowanceRules.remaining(4, false)).isEqualTo(1);
    assertThat(DirectAllowanceRules.remaining(5, false)).isZero();
    assertThat(DirectAllowanceRules.remaining(5, true)).isNull();
    assertThat(DirectAllowanceRules.canConsume(5, false)).isFalse();
    assertThat(DirectAllowanceRules.canConsume(5, true)).isTrue();
  }
}
