package com.waygo;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.waygo.chat.mapper.ConversationMapper;
import com.waygo.chat.service.impl.ConversationServiceImpl;
import com.waygo.platform.exception.ApiError;
import com.waygo.relation.dto.PairState;
import com.waygo.relation.service.RelationService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DirectConversationServiceTest {
  private final ConversationMapper mapper = mock(ConversationMapper.class);
  private final RelationService relations = mock(RelationService.class);
  private final ConversationServiceImpl service =
      new ConversationServiceImpl(mapper, relations, java.time.Clock.systemUTC());

  @Test
  void summaryUsesActorAllowanceAndExposesPeer() {
    when(mapper.list(11)).thenReturn(List.of(Map.of("id", 3L)));
    when(mapper.conversation(3))
        .thenReturn(List.of(Map.of("kind", 1, "low_user_id", 11L, "high_user_id", 12L)));
    when(relations.lockPair(11, 12)).thenReturn(new PairState(1, 11, 12, 5, false, false));
    var result = service.list(11).getFirst();
    assertThat(result.peerUserId()).isEqualTo("12");
    assertThat(result.remainingDirectMessages()).isZero();
    assertThat(result.canSend()).isFalse();
    when(relations.lockPair(11, 12)).thenReturn(new PairState(1, 11, 12, 5, true, false));
    assertThat(service.list(11).getFirst().remainingDirectMessages()).isNull();
    assertThat(service.list(11).getFirst().canSend()).isTrue();
  }

  @Test
  void blockedPairCannotCreateConversation() {
    when(relations.lockPair(11, 12)).thenReturn(new PairState(1, 11, 12, 0, true, true));
    assertThatThrownBy(() -> service.direct(11, 12, null))
        .isInstanceOfSatisfying(
            ApiError.class, error -> assertThat(error.code()).isEqualTo("NOT_FOUND"));
    verifyNoInteractions(mapper);
  }
}
