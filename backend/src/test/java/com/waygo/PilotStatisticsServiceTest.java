package com.waygo;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.waygo.identity.service.PermissionService;
import com.waygo.operations.mapper.PilotStatisticsMapper;
import com.waygo.operations.service.impl.PilotStatisticsServiceImpl;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PilotStatisticsServiceTest {
  @Test
  void projectionsUseAllHistoricalTripsDeduplicateParticipationAndKeepFractionalMedian() {
    var mapper = mock(PilotStatisticsMapper.class);
    var permissions = mock(PermissionService.class);
    Instant now = Instant.parse("2027-01-10T00:00:00Z");
    var service =
        new PilotStatisticsServiceImpl(mapper, permissions, Clock.fixed(now, ZoneOffset.UTC));
    when(mapper.cohort(any(), any(), any()))
        .thenReturn(
            List.of(
                Map.of(
                    "id",
                    1L,
                    "status",
                    2,
                    "applied",
                    1,
                    "expired",
                    0,
                    "first_seconds",
                    new BigDecimal("1.5"),
                    "reported",
                    1),
                Map.of(
                    "id",
                    2L,
                    "status",
                    1,
                    "applied",
                    1,
                    "expired",
                    1,
                    "first_seconds",
                    new BigDecimal("4.5"),
                    "reported",
                    0)));
    when(mapper.participants(any(), any()))
        .thenReturn(
            List.of(
                Map.of("user_id", 10L, "trip_id", 1L), Map.of("user_id", 10L, "trip_id", 1L),
                Map.of("user_id", 10L, "trip_id", 2L), Map.of("user_id", 11L, "trip_id", 1L)));
    when(mapper.coverageStart()).thenReturn("2026-12-01T00:00:00Z");
    var snapshot = service.query(10, "2027-01-01", "2027-01-02");
    var result = snapshot.statistics();
    assertThat(result.published()).isEqualTo(2);
    assertThat(result.withApplications()).isEqualTo(2);
    assertThat(result.everConfirmed()).isEqualTo(2);
    assertThat(result.cancelled()).isEqualTo(1);
    assertThat(result.expired()).isEqualTo(1);
    assertThat(result.medianFirstConfirmationSeconds()).isEqualTo(3);
    assertThat(result.repeatUserRate()).isEqualTo(.5);
    assertThat(result.reportedTripRate()).isEqualTo(.5);
    assertThat(snapshot.asOf()).isEqualTo(now);
    var order = inOrder(permissions, mapper);
    order.verify(permissions).requireRole(10, "operator");
    order
        .verify(mapper)
        .cohort(
            Timestamp.from(Instant.parse("2026-12-31T16:00:00Z")),
            Timestamp.from(Instant.parse("2027-01-02T16:00:00Z")),
            Timestamp.from(now));
  }
}
