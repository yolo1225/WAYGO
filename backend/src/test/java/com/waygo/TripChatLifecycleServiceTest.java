package com.waygo;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.waygo.chat.mapper.ChatLifecycleMapper;
import com.waygo.chat.mapper.ConversationMapper;
import com.waygo.chat.service.TripChatLifecycleService;
import com.waygo.chat.service.impl.TripChatLifecycleServiceImpl;
import org.junit.jupiter.api.Test;

class TripChatLifecycleServiceTest {
  private final ChatLifecycleMapper mapper = mock(ChatLifecycleMapper.class);
  private final ConversationMapper conversations = mock(ConversationMapper.class);
  private final TripChatLifecycleService service =
      new TripChatLifecycleServiceImpl(
          mapper,
          conversations,
          java.time.Clock.systemUTC(),
          mock(org.springframework.context.ApplicationEventPublisher.class));

  @Test
  void leavingRevokesOnlyTheSpecifiedParticipationPeriod() {
    service.revokeParticipation(301L);
    verify(mapper).revokeParticipation(301L);
    verifyNoMoreInteractions(mapper);
  }

  @Test
  void alreadyRevokedParticipationCanBeRevokedAgain() {
    when(mapper.revokeParticipation(301L)).thenReturn(1, 0);
    service.revokeParticipation(301L);
    service.revokeParticipation(301L);
    verify(mapper, times(2)).revokeParticipation(301L);
  }

  @Test
  void persistenceFailureMustReachTheCallingTripTransaction() {
    var failure = new IllegalStateException("injected membership write failure");
    doThrow(failure).when(mapper).revokeParticipation(301L);
    assertThatThrownBy(() -> service.revokeParticipation(301L)).isSameAs(failure);
  }

  @Test
  void endedTripWithoutGroupDoesNotCreateAGroup() {
    when(conversations.groupId(10)).thenReturn(null);
    when(conversations.groupId(11)).thenReturn(null);
    service.tripEnded(10, false);
    service.tripEnded(11, true);
    verify(conversations).groupId(10);
    verify(conversations).groupId(11);
    verifyNoMoreInteractions(conversations);
    verifyNoInteractions(mapper);
  }

  @Test
  void cancellationAndExpiryKeepMembershipAndEmitDifferentSystemEvents() {
    when(conversations.groupId(10)).thenReturn(5L);
    when(conversations.lockConversation(5))
        .thenReturn(java.util.List.of(java.util.Map.of("last_seq", 7L)));
    service.tripEnded(10, false);
    service.tripEnded(10, true);
    verify(conversations).insertSystem(eq(5L), eq(7L), eq("TRIP_CANCELLED"), eq(10L), any());
    verify(conversations).insertSystem(eq(5L), eq(7L), eq("TRIP_EXPIRED"), eq(10L), any());
    verifyNoInteractions(mapper);
  }
}
