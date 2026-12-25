package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.when;

import com.waygo.trip.mapper.TripMapper;
import com.waygo.trip.service.TripExpiryService;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.Mockito;

class TripExpiryServiceTest {
  private static final Instant END = Instant.parse("2027-01-08T08:30:00Z");

  @Test
  void doesNotExpireBeforeWindowEnd() {
    TripMapper mapper = Mockito.mock(TripMapper.class);
    when(mapper.findTripForUpdate(1L)).thenReturn(List.of(trip(1, END.toEpochMilli())));

    boolean expired =
        expiry(mapper, java.time.Clock.fixed(END.minusSeconds(1), java.time.ZoneOffset.UTC))
            .expireOne(1L, END.minusSeconds(1));

    assertThat(expired).isFalse();
    Mockito.verify(mapper, Mockito.never()).expireTrip(any(Long.class), any(Timestamp.class));
  }

  @Test
  void expiresAtExactWindowEndAndCleansSideEffectsOnce() {
    TripMapper mapper = Mockito.mock(TripMapper.class);
    when(mapper.findTripForUpdate(1L)).thenReturn(List.of(trip(1, END.toEpochMilli())));
    when(mapper.currentMembers(1L)).thenReturn(List.of(Map.of("userId", 2L)));
    when(mapper.pendingApplications(1L)).thenReturn(List.of(Map.of("id", 10L)));
    when(mapper.terminateApplication(10L, 5)).thenReturn(1);
    when(mapper.expireTrip(eq(1L), any(Timestamp.class))).thenReturn(1);
    when(mapper.lastInsertedId()).thenReturn(99L);

    boolean expired =
        expiry(mapper, java.time.Clock.fixed(END, java.time.ZoneOffset.UTC)).expireOne(1L, END);

    assertThat(expired).isTrue();
    InOrder order = inOrder(mapper);
    order.verify(mapper).terminateApplication(10L, 5);
    order.verify(mapper).removeCurrentApplication(10L);
    order.verify(mapper).endTripParticipations(1L, 3);
    order.verify(mapper).removeTripCurrentParticipations(1L);
    order.verify(mapper).invalidateContacts(1L, 4);
    order.verify(mapper).expireTrip(eq(1L), any(Timestamp.class));
    order.verify(mapper).createLifecycleNotification(2L, 1L, 99L, "TRIP_EXPIRED");
  }

  @Test
  void acceptsMysqlLocalDateTimeAtExactBoundary() {
    TripMapper mapper = Mockito.mock(TripMapper.class);
    Map<String, Object> row = trip(1, END.toEpochMilli());
    row.put("departureEnd", java.time.LocalDateTime.ofInstant(END, java.time.ZoneOffset.UTC));
    when(mapper.findTripForUpdate(1L)).thenReturn(List.of(row));
    when(mapper.expireTrip(eq(1L), any(Timestamp.class))).thenReturn(1);
    assertThat(expiry(mapper, java.time.Clock.systemUTC()).expireOne(1L, END)).isTrue();
  }

  @Test
  void schedulerUsesInjectedClockAndProductionBatch() {
    TripMapper mapper = Mockito.mock(TripMapper.class);
    when(mapper.findDueTripIds(Timestamp.from(END), 100)).thenReturn(List.of());
    expiry(mapper, java.time.Clock.fixed(END, java.time.ZoneOffset.UTC)).scheduledExpire();
    Mockito.verify(mapper).findDueTripIds(Timestamp.from(END), 100);
  }

  private static TripExpiryService expiry(TripMapper mapper, java.time.Clock clock) {
    var adapter = new com.waygo.trip.service.impl.TripLifecycleAdapters(mapper);
    return new TripExpiryService(
        mapper,
        clock,
        adapter,
        adapter,
        Mockito.mock(com.waygo.chat.service.TripChatLifecycleService.class));
  }

  private static Map<String, Object> trip(long status, long departureEnd) {
    Map<String, Object> row = new HashMap<>();
    row.put("status", status);
    row.put("departureEnd", departureEnd);
    return row;
  }
}
