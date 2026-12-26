package com.waygo;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.waygo.contact.mapper.ContactLifecycleMapper;
import com.waygo.contact.service.impl.TripContactLifecycleServiceImpl;
import org.junit.jupiter.api.Test;

class TripContactLifecycleServiceTest {
  private final ContactLifecycleMapper mapper = mock(ContactLifecycleMapper.class);
  private final TripContactLifecycleServiceImpl service =
      new TripContactLifecycleServiceImpl(mapper);

  @Test
  void tripCancellationOrExpiryInvalidatesEveryStillActiveCardForTheTrip() {
    service.invalidate(41L, 3);

    verify(mapper).invalidateContacts(41L, 3);
    verify(mapper).invalidateRequestsForTrip(41L);
  }

  @Test
  void leavingParticipationInvalidatesCardsBoundToThatParticipationPeriod() {
    service.invalidateParticipation(92L);

    verify(mapper).invalidateParticipation(92L);
    verify(mapper).invalidateRequestsForParticipation(92L);
  }
}
