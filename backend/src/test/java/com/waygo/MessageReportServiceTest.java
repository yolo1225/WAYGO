package com.waygo;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.waygo.chat.mapper.ConversationMapper;
import com.waygo.chat.service.ConversationService;
import com.waygo.chat.service.impl.MessageReportServiceImpl;
import com.waygo.platform.exception.ApiError;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MessageReportServiceTest {
  private final ConversationMapper mapper = mock(ConversationMapper.class);
  private final ConversationService conversations = mock(ConversationService.class);
  private final MessageReportServiceImpl service =
      new MessageReportServiceImpl(mapper, conversations);

  @Test
  void missingOrInvisibleTargetsNeverReadContext() {
    when(mapper.reportMessage(17)).thenReturn(List.of(text(17, 8, "target")));
    denied(404, () -> service.evidence(11, 17));
    verify(mapper, never())
        .reportContext(anyLong(), anyLong(), anyLong(), anyLong(), anyBoolean(), anyInt());
    when(conversations.canRead(11, 7)).thenReturn(true);
    when(mapper.membership(7, 11)).thenReturn(List.of(Map.of("first_visible_seq", 9L)));
    denied(404, () -> service.evidence(11, 17));
    verify(mapper).reportVisible(7, 11, 9, 17);
    verify(mapper, never())
        .reportContext(anyLong(), anyLong(), anyLong(), anyLong(), anyBoolean(), anyInt());
  }

  @Test
  void ownTextAndSystemOrCardTargetsAreRejectedAfterVisibilityCheck() {
    when(conversations.canRead(11, 7)).thenReturn(true);
    when(mapper.reportVisible(7, 11, 1, 17)).thenReturn(List.of(Map.of("id", 17L)));
    for (int kind : new int[] {1, 2, 3}) {
      var row = new java.util.HashMap<String, Object>(text(17, 11, "own"));
      row.put("kind", kind);
      if (kind == 2) row.remove("sender_id");
      when(mapper.reportMessage(17)).thenReturn(List.of(row));
      denied(400, () -> service.evidence(11, 17));
    }
  }

  @Test
  void nearestVisibleTextIsOrderedAndOnlyMinimalFieldsAreReturned() {
    when(conversations.canRead(11, 7)).thenReturn(true);
    when(mapper.reportMessage(17)).thenReturn(List.of(text(17, 8, "phone 13800138000")));
    when(mapper.reportVisible(7, 11, 1, 17)).thenReturn(List.of(Map.of("id", 17L)));
    when(mapper.reportContext(7, 11, 1, 17, false, 2))
        .thenReturn(List.of(text(15, 11, "own context"), text(12, 8, "earlier")));
    when(mapper.reportContext(7, 11, 1, 17, true, 2)).thenReturn(List.of(text(23, 8, "later")));
    var result = service.evidence(11, 17);
    assertThat(result).extracting(item -> item.relativePosition()).containsExactly(-2, -1, 0, 1);
    assertThat(result).extracting(item -> item.messageId()).containsExactly("12", "15", "17", "23");
    assertThat(result.get(1).senderId()).isEqualTo("11");
    assertThat(result.get(2).text()).isEqualTo("phone 13800138000");
  }

  private static Map<String, Object> text(long id, long sender, String body) {
    return Map.of(
        "id",
        id,
        "conversation_id",
        7L,
        "seq_no",
        id,
        "sender_id",
        sender,
        "kind",
        1,
        "body",
        body,
        "created_at",
        Timestamp.from(Instant.parse("2026-12-26T08:00:00Z")));
  }

  private static void denied(int status, Runnable operation) {
    assertThatThrownBy(operation::run)
        .isInstanceOfSatisfying(
            ApiError.class, error -> assertThat(error.status()).isEqualTo(status));
  }
}
