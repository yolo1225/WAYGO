package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.waygo.chat.mapper.ConversationMapper;
import com.waygo.chat.service.impl.ConversationServiceImpl;
import com.waygo.relation.service.RelationService;
import java.time.*;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GroupChatPermissionServiceTest {
  private static final Instant END = Instant.parse("2027-01-01T10:00:00Z");

  @Test
  void productionSummaryUsesFrozenMembersAndExactArchiveDeadline() {
    var mapper = mock(ConversationMapper.class);
    when(mapper.list(11)).thenReturn(List.of(Map.of("id", 5L)));
    when(mapper.conversation(5)).thenReturn(List.of(Map.of("kind", 2, "trip_id", 10L)));
    when(mapper.membership(5, 11))
        .thenReturn(List.of(Map.of("participation_id", 301L, "first_visible_seq", 1L)));
    when(mapper.trip(10))
        .thenReturn(
            List.of(
                Map.of(
                    "status", 3, "departure_end", LocalDateTime.ofInstant(END, ZoneOffset.UTC))));
    var member = Map.<String, Object>of("user_id", 11L);
    when(mapper.members(5)).thenReturn(List.of(member, member, member));
    Instant deadline = END.plus(Duration.ofDays(1));
    for (Instant instant : List.of(END.minusMillis(1), END, deadline.minusMillis(1))) {
      var service =
          new ConversationServiceImpl(
              mapper, mock(RelationService.class), Clock.fixed(instant, ZoneOffset.UTC));
      assertThat(service.list(11).getFirst().canSend()).isTrue();
    }
    for (Instant instant : List.of(deadline, deadline.plusMillis(1))) {
      var service =
          new ConversationServiceImpl(
              mapper, mock(RelationService.class), Clock.fixed(instant, ZoneOffset.UTC));
      assertThat(service.list(11).getFirst().canSend()).isFalse();
    }
    var service =
        new ConversationServiceImpl(
            mapper, mock(RelationService.class), Clock.fixed(END, ZoneOffset.UTC));
    when(mapper.members(5)).thenReturn(List.of(member, member));
    assertThat(service.list(11).getFirst().canSend()).isFalse();
    when(mapper.members(5)).thenReturn(List.of(member, member, member));
    when(mapper.trip(10))
        .thenReturn(
            List.of(
                Map.of(
                    "status", 2, "departure_end", LocalDateTime.ofInstant(END, ZoneOffset.UTC))));
    assertThat(service.list(11).getFirst().canSend()).isFalse();
  }
}
