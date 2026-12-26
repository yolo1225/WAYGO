package com.waygo.contact.service.impl;

import com.waygo.contact.mapper.ContactLifecycleMapper;
import com.waygo.contact.service.TripContactLifecycleService;
import org.springframework.stereotype.Service;

@Service
public class TripContactLifecycleServiceImpl implements TripContactLifecycleService {
  private final ContactLifecycleMapper mapper;

  public TripContactLifecycleServiceImpl(ContactLifecycleMapper mapper) {
    this.mapper = mapper;
  }

  public void invalidate(long tripId, int reason) {
    mapper.invalidateContacts(tripId, reason);
    mapper.invalidateRequestsForTrip(tripId);
  }

  public void invalidateParticipation(long participationId) {
    mapper.invalidateParticipation(participationId);
    mapper.invalidateRequestsForParticipation(participationId);
  }
}
