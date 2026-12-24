package com.waygo.events.service.impl;

import com.waygo.events.mapper.LifecycleEventMapper;
import com.waygo.events.service.NotificationEventService;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class NotificationEventServiceImpl implements NotificationEventService {
  private final LifecycleEventMapper mapper;

  public NotificationEventServiceImpl(LifecycleEventMapper mapper) {
    this.mapper = mapper;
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
  }
}
