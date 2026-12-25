package com.waygo;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.waygo.chat.mapper.ConversationMapper;
import com.waygo.chat.service.impl.ConversationServiceImpl;
import com.waygo.platform.exception.ApiError;
import com.waygo.relation.service.RelationService;
import org.junit.jupiter.api.Test;

class ConversationServiceMessagesTest {
  private final ConversationServiceImpl service =
      new ConversationServiceImpl(
          mock(ConversationMapper.class), mock(RelationService.class), java.time.Clock.systemUTC());

  @Test
  void beforeAndAfterCannotBeCombined() {
    assertThatThrownBy(() -> service.messages(1L, 2L, 3L, 4L, 20))
        .isInstanceOf(ApiError.class)
        .hasMessageContaining("beforeSeq");
  }

  @Test
  void limitMustBePositive() {
    assertThatThrownBy(() -> service.messages(1L, 2L, null, null, 0))
        .isInstanceOf(ApiError.class)
        .hasMessageContaining("limit");
  }
}
