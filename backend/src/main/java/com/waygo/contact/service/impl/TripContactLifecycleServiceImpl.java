package com.waygo.contact.service.impl;

import com.waygo.contact.mapper.ContactLifecycleMapper;
import com.waygo.contact.service.TripContactLifecycleService;
import org.springframework.stereotype.Service;

@Service
public class TripContactLifecycleServiceImpl
    implements TripContactLifecycleService, com.waygo.relation.service.BlockEffect {
  private final ContactLifecycleMapper mapper;

  public TripContactLifecycleServiceImpl(ContactLifecycleMapper mapper) {
    this.mapper = mapper;
  }

  /** Synchronous listener participates in the account status transaction. */
  @org.springframework.context.event.EventListener
  public void accountStatusChanged(com.waygo.identity.dto.AccountStatusChanged event) {
    if (!event.disabled()) return;
    mapper.invalidateAccountRequests(event.userId());
    mapper.invalidateAccountCards(event.userId());
    mapper.deleteAccountSecrets(event.userId());
  }

  public void invalidate(long tripId, int reason) {
    mapper.invalidateContacts(tripId, reason);
    mapper.invalidateRequestsForTrip(tripId);
  }

  public void invalidateParticipation(long participationId) {
    mapper.invalidateParticipation(participationId);
    mapper.invalidateRequestsForParticipation(participationId);
  }

  @Override
  @org.springframework.transaction.annotation.Transactional
  public void invalidatePair(long first, long second) {
    mapper.invalidatePairRequests(first, second);
    mapper.invalidatePairCards(first, second);
    mapper.deletePairSecrets(first, second);
  }

  @Override
  public void invalidate(long first, long second) {
    invalidatePair(first, second);
  }
}
