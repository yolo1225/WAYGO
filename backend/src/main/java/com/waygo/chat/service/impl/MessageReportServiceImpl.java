package com.waygo.chat.service.impl;

import com.waygo.chat.dto.ReportTextEvidence;
import com.waygo.chat.mapper.ConversationMapper;
import com.waygo.chat.service.ConversationService;
import com.waygo.chat.service.MessageReportService;
import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MessageReportServiceImpl implements MessageReportService {
  private static final int TEXT = 1;
  private static final int CONTEXT_LIMIT = 2;
  private final ConversationMapper mapper;
  private final ConversationService conversations;

  public MessageReportServiceImpl(ConversationMapper mapper, ConversationService conversations) {
    this.mapper = mapper;
    this.conversations = conversations;
  }

  @Override
  @Transactional(readOnly = true)
  public List<ReportTextEvidence> evidence(long viewer, long messageId) {
    var rows = mapper.reportMessage(messageId);
    if (rows.isEmpty()) throw missing();
    var target = rows.getFirst();
    long conversation = number(target, "conversation_id");
    if (!conversations.canRead(viewer, conversation)) throw missing();
    var memberships = mapper.membership(conversation, viewer);
    long first = memberships.isEmpty() ? 1 : number(memberships.getFirst(), "first_visible_seq");
    long seq = number(target, "seq_no");
    if (mapper.reportVisible(conversation, viewer, first, seq).isEmpty()) throw missing();
    if (number(target, "kind") != TEXT || number(target, "sender_id") == viewer)
      throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "只能举报他人普通文字消息");
    var before =
        new ArrayList<>(
            mapper.reportContext(conversation, viewer, first, seq, false, CONTEXT_LIMIT));
    Collections.reverse(before);
    var result = new ArrayList<ReportTextEvidence>();
    for (int i = 0; i < before.size(); i++) result.add(project(before.get(i), i - before.size()));
    result.add(project(target, 0));
    var after = mapper.reportContext(conversation, viewer, first, seq, true, CONTEXT_LIMIT);
    for (int i = 0; i < after.size(); i++) result.add(project(after.get(i), i + 1));
    return List.copyOf(result);
  }

  private static ReportTextEvidence project(Map<String, Object> row, int position) {
    Object date = row.get("created_at");
    String time =
        date instanceof Timestamp stamp
            ? stamp.toInstant().toString()
            : ((LocalDateTime) date).toInstant(ZoneOffset.UTC).toString();
    return new ReportTextEvidence(
        position,
        String.valueOf(row.get("id")),
        String.valueOf(row.get("conversation_id")),
        String.valueOf(row.get("sender_id")),
        time,
        (String) row.get("body"));
  }

  private static long number(Map<String, Object> row, String key) {
    return ((Number) row.get(key)).longValue();
  }

  private static ApiError missing() {
    return new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "消息不存在或当前不可见");
  }
}
