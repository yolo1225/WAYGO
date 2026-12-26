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
  void disabledAccountInvalidatesRequestsAndCardsBeforeDeletingAllSecrets() {
    service.accountStatusChanged(new com.waygo.identity.dto.AccountStatusChanged(11, true));
    var order = org.mockito.Mockito.inOrder(mapper);
    order.verify(mapper).invalidateAccountRequests(11);
    order.verify(mapper).invalidateAccountCards(11);
    order.verify(mapper).deleteAccountSecrets(11);
    order.verifyNoMoreInteractions();
  }

  @Test
  void restoredAccountDoesNotRecreateRequestsCardsOrSecrets() {
    service.accountStatusChanged(new com.waygo.identity.dto.AccountStatusChanged(11, false));
    org.mockito.Mockito.verifyNoInteractions(mapper);
  }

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

  @Test
  void blockingInvalidatesPairRequestsAndCardsAndDeletesEveryStoredSecret() {
    service.invalidatePair(11, 12);
    verify(mapper).invalidatePairRequests(11, 12);
    verify(mapper).invalidatePairCards(11, 12);
    verify(mapper).deletePairSecrets(11, 12);
  }
}
