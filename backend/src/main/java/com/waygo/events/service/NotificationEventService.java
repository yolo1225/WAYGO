package com.waygo.events.service;

import java.util.List;
import java.util.Map;

/** Public boundary for lifecycle events and notifications. */
public interface NotificationEventService {

  long createEvent(String type, long aggregateId);

  void notifyMembers(List<Map<String, Object>> members, long tripId, long eventId, String kind);

  void notifyUser(long userId, long tripId, long eventId, String kind);

  void notifyContact(long userId, long tripId, long requestId, Long cardId, String kind);
}
