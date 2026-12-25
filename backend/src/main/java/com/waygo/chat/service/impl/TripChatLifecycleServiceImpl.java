package com.waygo.chat.service.impl;

import com.waygo.chat.dto.ChatMembershipChanged;
import com.waygo.chat.dto.GroupChatResult;
import com.waygo.chat.mapper.ChatLifecycleMapper;
import com.waygo.chat.mapper.ConversationMapper;
import com.waygo.chat.service.TripChatLifecycleService;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TripChatLifecycleServiceImpl implements TripChatLifecycleService {
  private final ChatLifecycleMapper lifecycle;
  private final ConversationMapper mapper;
  private final Clock clock;
  private final ApplicationEventPublisher events;

  public TripChatLifecycleServiceImpl(
      ChatLifecycleMapper lifecycle,
      ConversationMapper mapper,
      Clock clock,
      ApplicationEventPublisher events) {
    this.lifecycle = lifecycle;
    this.mapper = mapper;
    this.clock = clock;
    this.events = events;
  }

  @Override
  @Transactional
  public GroupChatResult synchronizeMembers(long tripId) {
    mapper.createGroup(tripId, Timestamp.from(clock.instant()));
    Long id = mapper.groupId(tripId);
    if (id == null) return new GroupChatResult(null);
    var conversation = mapper.lockConversation(id).getFirst();
    long first = ((Number) conversation.get("last_seq")).longValue() + 1;
    var added = mapper.missingMembers(tripId);
    for (var member : added) {
      mapper.addMember(
          ((Number) member.get("participation_id")).longValue(),
          tripId,
          ((Number) member.get("user_id")).longValue(),
          id,
          first);
    }
    for (var member : added)
      system(id, "MEMBER_JOINED", ((Number) member.get("participation_id")).longValue());
    if (!added.isEmpty()) changed(id, null);
    return new GroupChatResult(Long.toString(id));
  }

  @Override
  @Transactional
  public void revokeParticipation(long participationId) {
    var participation = mapper.participation(participationId);
    if (lifecycle.revokeParticipation(participationId) == 0 || participation.isEmpty()) return;
    var row = participation.getFirst();
    Long group = mapper.groupId(((Number) row.get("trip_id")).longValue());
    if (group != null) {
      system(group, "MEMBER_LEFT", participationId);
      changed(group, ((Number) row.get("user_id")).longValue());
    }
  }

  @Override
  @Transactional
  public void tripEnded(long tripId, boolean expired) {
    Long group = mapper.groupId(tripId);
    if (group == null) return;
    system(group, expired ? "TRIP_EXPIRED" : "TRIP_CANCELLED", tripId);
    changed(group, null);
  }

  private void system(long group, String code, long reference) {
    mapper.lockConversation(group);
    mapper.bump(group);
    long seq = ((Number) mapper.lockConversation(group).getFirst().get("last_seq")).longValue();
    mapper.insertSystem(group, seq, code, reference, Timestamp.from(clock.instant()));
  }

  private void changed(long group, Long removed) {
    var users = new ArrayList<Long>();
    for (var member : mapper.members(group))
      users.add(((Number) member.get("user_id")).longValue());
    if (removed != null) users.add(removed);
    events.publishEvent(new ChatMembershipChanged(users));
  }
}
