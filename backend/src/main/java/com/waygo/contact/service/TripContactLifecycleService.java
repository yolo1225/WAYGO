package com.waygo.contact.service;

/** Public boundary for invalidating trip contact channels. */
public interface TripContactLifecycleService {
  void invalidate(long tripId, int reason);

  default void invalidateParticipation(long participationId) {}

  default void invalidatePair(long first, long second) {}
}
