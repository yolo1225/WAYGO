package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.waygo.identity.service.AuthService;
import com.waygo.platform.exception.ApiError;
import com.waygo.trip.mapper.TripMapper;
import com.waygo.trip.service.impl.TripServiceImpl;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.ObjectMapper;

class TripLifecycleServiceTest {
  @Test
  void administratorCancellationRechecksExpiryAfterScheduleLockWait() {
    var now = java.time.Instant.parse("2027-01-01T00:00:00Z");
    var mapper = mock(TripMapper.class);
    when(mapper.ownerId(20)).thenReturn(10L);
    when(mapper.findTripForUpdate(20))
        .thenReturn(
            java.util.List.of(
                java.util.Map.of("status", 1, "departureEnd", java.sql.Timestamp.from(now))));
    var service =
        new TripServiceImpl(
            mapper,
            mock(AuthService.class),
            new ObjectMapper(),
            mock(com.waygo.events.service.NotificationEventService.class),
            mock(com.waygo.contact.service.TripContactLifecycleService.class),
            mock(com.waygo.chat.service.TripChatLifecycleService.class),
            java.time.Clock.fixed(now, java.time.ZoneOffset.UTC));
    assertThatThrownBy(() -> service.cancelByAdministrator(20, now.minusSeconds(1)))
        .isInstanceOfSatisfying(
            ApiError.class, error -> assertThat(error.code()).isEqualTo("STATE_CHANGED"));
    verify(mapper).lockSchedule(10);
    verify(mapper, never()).cancelTrip(anyLong(), anyLong());
  }

  private final TripMapper mapper = mock(TripMapper.class);
  private final ObjectMapper json = new ObjectMapper();
  private final TripServiceImpl service =
      new TripServiceImpl(
          mapper,
          mock(AuthService.class),
          json,
          new com.waygo.trip.service.impl.TripLifecycleAdapters(mapper),
          new com.waygo.trip.service.impl.TripLifecycleAdapters(mapper),
          mock(com.waygo.chat.service.TripChatLifecycleService.class),
          java.time.Clock.systemUTC());
  private final MockHttpServletRequest request = new MockHttpServletRequest();

  @BeforeEach
  void bindUser() {
    request.setAttribute("waygo.userId", 1L);
    request.addHeader("Idempotency-Key", "lifecycle-test");
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
  }

  @AfterEach
  void clearUser() {
    RequestContextHolder.resetRequestAttributes();
  }

  private Map<String, Object> trip(long owner, int status) {
    return Map.of(
        "ownerId",
        owner,
        "status",
        status,
        "version",
        7L,
        "departureEnd",
        LocalDateTime.now(ZoneOffset.UTC).plusDays(1),
        "capacity",
        2,
        "confirmed",
        1);
  }

  @Test
  void pausePreservesExistingMemberAndPendingApplication() {
    when(mapper.findTripForUpdate(10L)).thenReturn(List.of(trip(1, 1)));
    when(mapper.updatePaused(10L, true, 7L)).thenReturn(1);
    assertThat(service.pauseTrip("10", request).paused()).isTrue();
    verify(mapper, never()).terminateApplication(anyLong(), anyInt());
    verify(mapper, never()).endTripParticipations(anyLong(), anyInt());
  }

  @Test
  void anotherUserCannotPause() {
    when(mapper.findTripForUpdate(10L)).thenReturn(List.of(trip(2, 1)));
    assertThatThrownBy(() -> service.pauseTrip("10", request)).isInstanceOf(ApiError.class);
    verify(mapper, never()).updatePaused(anyLong(), anyBoolean(), anyLong());
  }

  @Test
  void terminalTripCannotResume() {
    for (int status : List.of(2, 3)) {
      when(mapper.findTripForUpdate(10L)).thenReturn(List.of(trip(1, status)));
      assertThatThrownBy(() -> service.resumeTrip("10", request)).isInstanceOf(ApiError.class);
    }
    verify(mapper, never()).updatePaused(anyLong(), anyBoolean(), anyLong());
  }

  @Test
  void concurrentVersionChangeRejectsPause() {
    when(mapper.findTripForUpdate(10L)).thenReturn(List.of(trip(1, 1)));
    when(mapper.updatePaused(10L, true, 7L)).thenReturn(0);
    assertThatThrownBy(() -> service.pauseTrip("10", request)).isInstanceOf(ApiError.class);
  }

  @Test
  void cancellationRequiresExplicitConfirmation() {
    assertThatThrownBy(() -> service.cancelTrip("10", json.createObjectNode(), request))
        .isInstanceOf(ApiError.class);
    verify(mapper, never()).endTripParticipations(anyLong(), anyInt());
  }

  @Test
  void ownerCancellationEndsApplicationsAndParticipations() {
    when(mapper.findTripForUpdate(10L)).thenReturn(List.of(trip(1, 1)));
    when(mapper.pendingApplications(10L)).thenReturn(List.of(Map.of("id", 20L, "userId", 3L)));
    when(mapper.terminateApplication(20L, 4)).thenReturn(1);
    when(mapper.cancelTrip(10L, 7L)).thenReturn(1);
    assertThat(
            service
                .cancelTrip("10", json.createObjectNode().put("confirmed", true), request)
                .status())
        .isEqualTo("CANCELLED");
    verify(mapper).removeCurrentApplication(20L);
    verify(mapper).endTripParticipations(10L, 2);
    verify(mapper).removeTripCurrentParticipations(10L);
    verify(mapper).invalidateContacts(10L, 3);
  }
}
