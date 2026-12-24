package com.waygo.trip.service.impl;

import com.waygo.chat.service.TripChatLifecycleService;
import com.waygo.contact.service.TripContactLifecycleService;
import com.waygo.events.service.NotificationEventService;
import com.waygo.trip.mapper.TripMapper;
import java.util.List;
import java.util.Map;

public class TripLifecycleAdapters
    implements NotificationEventService, TripContactLifecycleService, TripChatLifecycleService {
  private final TripMapper mapper;

  public TripLifecycleAdapters(TripMapper mapper) {
    this.mapper = mapper;
  }

  @Override
  public long createEvent(String type, long aggregateId) {
    mapper.createLifecycleEvent(type, aggregateId);
    return mapper.lastInsertedId();
  }

  @Override
  public void notifyMembers(
      List<Map<String, Object>> members, long tripId, long eventId, String kind) {
    for (Map<String, Object> member : members) {
      Object id = member.get("userId");
      if (id instanceof Number)
        mapper.createLifecycleNotification(((Number) id).longValue(), tripId, eventId, kind);
    }
  }

  @Override
  public void notifyUser(long userId, long tripId, long eventId, String kind) {
    mapper.createLifecycleNotification(userId, tripId, eventId, kind);
  }

  @Override
  public void invalidate(long tripId, int reason) {
    mapper.invalidateContacts(tripId, reason);
  }

  @Override
  public void revokeParticipation(long participationId) {}
}
