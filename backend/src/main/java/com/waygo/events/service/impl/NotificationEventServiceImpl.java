package com.waygo.events.service.impl;

import com.waygo.events.dto.NotificationChanged;
import com.waygo.events.mapper.LifecycleEventMapper;
import com.waygo.events.service.NotificationEventService;
import java.util.List;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

@Service
public class NotificationEventServiceImpl implements NotificationEventService {
  private final LifecycleEventMapper mapper;
  private final ApplicationEventPublisher eventPublisher;

  public NotificationEventServiceImpl(
      LifecycleEventMapper mapper, ApplicationEventPublisher eventPublisher) {
    this.mapper = mapper;
    this.eventPublisher = eventPublisher;
  }

  public long createEvent(String type, long aggregateId) {
    mapper.createLifecycleEvent(type, aggregateId);
    return mapper.lastInsertedId();
  }

  public void notifyMembers(
      List<Map<String, Object>> members, long tripId, long eventId, String kind) {
    for (Map<String, Object> member : members)
      notifyUser(Long.parseLong(member.get("userId").toString()), tripId, eventId, kind);
  }

  public void notifyUser(long userId, long tripId, long eventId, String kind) {
    mapper.createLifecycleNotification(userId, tripId, eventId, kind);
    eventPublisher.publishEvent(new NotificationChanged(List.of(userId)));
  }

  @Override
  public void notifyContact(long userId, long tripId, long requestId, Long cardId, String kind) {
    long aggregateId = cardId == null ? requestId : cardId;
    mapper.createLifecycleEvent(kind, aggregateId);
    long eventId = mapper.lastInsertedId();
    mapper.createContactNotification(userId, tripId, eventId, kind, requestId, cardId);
    eventPublisher.publishEvent(new NotificationChanged(List.of(userId)));
  }
}
