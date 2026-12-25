package com.waygo;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.waygo.chat.mapper.ConversationMapper;
import com.waygo.chat.service.impl.ConversationServiceImpl;
import com.waygo.platform.exception.ApiError;
import com.waygo.relation.dto.PairState;
import com.waygo.relation.service.RelationService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ConversationSendServiceTest {
  @Test
  void realtimeHintRequiresVisibilityOfTheSpecificMessage() {
    when(mapper.conversation(5))
        .thenReturn(List.of(Map.of("kind", 1, "low_user_id", 11L, "high_user_id", 12L)));
    when(mapper.message(5, 11, 1, 7)).thenReturn(List.of(Map.of("id", 9L)));
    assertThat(service.canReceive(11, 5, 7)).isTrue();
    when(mapper.message(5, 11, 1, 7)).thenReturn(List.of());
    assertThat(service.canReceive(11, 5, 7)).isFalse();
    assertThat(service.canReceive(99, 5, 7)).isFalse();
  }

  private final ConversationMapper mapper = mock(ConversationMapper.class);
  private final RelationService relations = mock(RelationService.class);
  private final ConversationServiceImpl service =
      new ConversationServiceImpl(mapper, relations, Clock.systemUTC());

  @Test
  void retryUsesPairBeforeConversationAndNeverDebitsAgain() throws Exception {
    var conversation = Map.<String, Object>of("kind", 1, "low_user_id", 11L, "high_user_id", 12L);
    when(mapper.conversation(5)).thenReturn(List.of(conversation));
    when(mapper.lockConversation(5)).thenReturn(List.of(conversation));
    when(relations.lockPair(11, 12)).thenReturn(new PairState(7, 11, 12, 5, false, false));
    var message =
        Map.<String, Object>of(
            "id",
            9L,
            "seq_no",
            4L,
            "sender_id",
            11L,
            "kind",
            1,
            "body",
            "hello",
            "created_at",
            "2027-01-01T00:00:00Z",
            "request_digest",
            MessageDigest.getInstance("SHA-256").digest("hello".getBytes(StandardCharsets.UTF_8)));
    when(mapper.retry(eq(5L), eq(11L), any())).thenReturn(List.of(message));
    assertThat(service.send(11, 5, "stable", "hello").messageId()).isEqualTo("9");
    var order = inOrder(relations, mapper);
    order.verify(relations).lockPair(11, 12);
    order.verify(mapper).lockConversation(5);
    verify(relations, never()).consume(any(), anyLong());
    verify(mapper, never()).bump(anyLong());
    assertThatThrownBy(() -> service.send(11, 5, "stable", "changed"))
        .isInstanceOfSatisfying(
            ApiError.class, e -> assertThat(e.code()).isEqualTo("IDEMPOTENCY_CONFLICT"));
  }

  @Test
  void outsiderCannotReadOrSendEvenWhenConversationExists() {
    when(mapper.conversation(5))
        .thenReturn(List.of(Map.of("kind", 1, "low_user_id", 11L, "high_user_id", 12L)));
    assertThatThrownBy(() -> service.send(99, 5, "x", "hello"))
        .isInstanceOfSatisfying(ApiError.class, e -> assertThat(e.code()).isEqualTo("NOT_FOUND"));
    assertThatThrownBy(() -> service.messages(99, 5, null, null, 20))
        .isInstanceOfSatisfying(ApiError.class, e -> assertThat(e.code()).isEqualTo("NOT_FOUND"));
    verifyNoInteractions(relations);
    verify(mapper, never()).lockConversation(anyLong());
  }
}
