package com.waygo;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.waygo.identity.service.PermissionService;
import com.waygo.operations.mapper.AccountAdminMapper;
import com.waygo.operations.service.impl.TripAdminServiceImpl;
import com.waygo.trip.service.TripService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class TripAdminServiceTest {
  private final AccountAdminMapper mapper = mock(AccountAdminMapper.class);
  private final PermissionService permissions = mock(PermissionService.class);
  private final TripService trips = mock(TripService.class);
  private final ObjectMapper json = new ObjectMapper();
  private final Instant now = Instant.parse("2026-12-26T00:00:00Z");
  private final TripAdminServiceImpl service =
      new TripAdminServiceImpl(mapper, permissions, trips, json, Clock.fixed(now, ZoneOffset.UTC));

  @Test
  void cancellationReusesLifecycleAtExactClockAndAuditsBeforeCompleting() {
    var digest = new AtomicReference<byte[]>();
    doAnswer(
            call -> {
              digest.set(call.getArgument(3));
              return null;
            })
        .when(mapper)
        .reserve(anyLong(), any(), any(), any());
    when(mapper.replay(anyLong(), any(), any()))
        .thenAnswer(call -> List.of(Map.of("request_digest", digest.get(), "expired", false)));
    when(trips.cancelByAdministrator(20, now)).thenReturn(null);
    service.cancel(
        10, 20, json.valueToTree(Map.of("confirmed", true, "reason", " reason ")), "key");
    var order = inOrder(permissions, mapper, trips);
    order.verify(permissions).require(10, "TRIP_MANAGE");
    order.verify(mapper).reserve(eq(10L), any(), any(), any());
    order.verify(mapper).replay(eq(10L), any(), any());
    order.verify(trips).cancelByAdministrator(20, now);
    order.verify(mapper).tripAudit(10, 20, "reason");
    order.verify(mapper).complete(eq(10L), any(), any(), anyString());
  }

  @Test
  void terminalLifecycleFailureDoesNotWriteAuditOrCompleteIdempotency() {
    var digest = new AtomicReference<byte[]>();
    doAnswer(
            call -> {
              digest.set(call.getArgument(3));
              return null;
            })
        .when(mapper)
        .reserve(anyLong(), any(), any(), any());
    when(mapper.replay(anyLong(), any(), any()))
        .thenAnswer(call -> List.of(Map.of("request_digest", digest.get(), "expired", false)));
    when(trips.cancelByAdministrator(20, now)).thenThrow(new IllegalStateException("terminal"));
    assertThatThrownBy(
            () ->
                service.cancel(
                    10, 20, json.valueToTree(Map.of("confirmed", true, "reason", "reason")), "key"))
        .isInstanceOf(IllegalStateException.class);
    verify(mapper, never()).tripAudit(anyLong(), anyLong(), anyString());
    verify(mapper, never()).complete(anyLong(), any(), any(), anyString());
  }
}
