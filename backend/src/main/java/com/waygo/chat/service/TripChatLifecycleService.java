package com.waygo.chat.service;

public interface TripChatLifecycleService {
  com.waygo.chat.dto.GroupChatResult synchronizeMembers(long tripId);

  void tripEnded(long tripId, boolean expired);

  void revokeParticipation(long participationId);
}
