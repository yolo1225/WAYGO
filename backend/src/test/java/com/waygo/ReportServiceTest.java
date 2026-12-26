package com.waygo;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.waygo.chat.service.MessageReportService;
import com.waygo.identity.dto.response.PublicProfileResponse;
import com.waygo.identity.service.AuthService;
import com.waygo.operations.mapper.ReportMapper;
import com.waygo.operations.service.impl.ReportServiceImpl;
import com.waygo.platform.exception.ApiError;
import com.waygo.trip.service.TripService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class ReportServiceTest {
  private final ReportMapper mapper = mock(ReportMapper.class);
  private final AuthService accounts = mock(AuthService.class);
  private final TripService trips = mock(TripService.class);
  private final MessageReportService messages = mock(MessageReportService.class);
  private final HttpServletRequest request = mock(HttpServletRequest.class);
  private final ObjectMapper json = new ObjectMapper();
  private final ReportServiceImpl service =
      new ReportServiceImpl(
          mapper,
          accounts,
          trips,
          messages,
          json,
          Clock.fixed(Instant.parse("2026-12-26T08:00:00Z"), ZoneOffset.UTC));

  @Test
  void userSnapshotWhitelistsOnlyIdAndPublicNickname() {
    prepare(null);
    when(accounts.publicProfile(request, "12"))
        .thenReturn(
            new PublicProfileResponse(
                "12",
                "公开昵称",
                "private-school",
                "private-college",
                "private-gender",
                "private-avatar"));
    var result =
        service.create(
            11,
            json.valueToTree(Map.of("targetKind", "USER", "targetId", "12", "reason", "reason")),
            request);
    assertThat(result.reportId()).isEqualTo("71");
    var snapshot = org.mockito.ArgumentCaptor.forClass(String.class);
    verify(mapper).evidence(eq(71L), eq(0), eq(12L), snapshot.capture());
    assertThat(json.readTree(snapshot.getValue()))
        .isEqualTo(json.valueToTree(Map.of("userId", "12", "nickname", "公开昵称")));
    verifyNoInteractions(trips, messages);
  }

  @Test
  void completedReplayDoesNotRecheckTargetOrWriteEvidence() {
    prepare(
        "{\"reportId\":\"71\",\"targetKind\":\"USER\",\"status\":\"PENDING\",\"createdAt\":\"2026-12-26T08:00:00Z\",\"publicResult\":null}");
    var result =
        service.create(
            11,
            json.valueToTree(Map.of("targetKind", "USER", "targetId", "12", "reason", "reason")),
            request);
    assertThat(result.reportId()).isEqualTo("71");
    verify(mapper, never()).insert(anyMap());
    verify(mapper, never()).evidence(anyLong(), anyInt(), anyLong(), anyString());
    verifyNoInteractions(accounts, trips, messages);
  }

  @Test
  void badKeyOrPageIsRejectedBeforePersistence() {
    for (String key : new String[] {"", " ", "汉字", "x".repeat(129)}) {
      when(request.getHeader("Idempotency-Key")).thenReturn(key);
      invalid(
          () ->
              service.create(
                  11,
                  json.valueToTree(Map.of("targetKind", "FEEDBACK", "reason", "why")),
                  request));
    }
    for (int limit : new int[] {0, 101}) invalid(() -> service.list(11, null, limit, null));
    invalid(() -> service.list(11, "UNKNOWN", 20, null));
    invalid(() -> service.list(11, null, 20, "broken"));
    verifyNoInteractions(mapper, accounts, trips, messages);
  }

  private void prepare(String summary) {
    when(request.getHeader("Idempotency-Key")).thenReturn("report-unit-key");
    var digest = new AtomicReference<byte[]>();
    doAnswer(
            call -> {
              digest.set(call.getArgument(2));
              return null;
            })
        .when(mapper)
        .reserve(anyLong(), any(), any());
    when(mapper.idempotency(anyLong(), any()))
        .thenAnswer(
            call -> {
              var row = new java.util.HashMap<String, Object>();
              row.put("request_digest", digest.get());
              row.put("expired", false);
              row.put("summary", summary);
              return List.of(row);
            });
    doAnswer(
            call -> {
              Map<String, Object> fields = call.getArgument(0);
              fields.put("id", 71L);
              return null;
            })
        .when(mapper)
        .insert(anyMap());
  }

  private static void invalid(Runnable operation) {
    assertThatThrownBy(operation::run)
        .isInstanceOfSatisfying(
            ApiError.class, error -> assertThat(error.code()).isEqualTo("VALIDATION_FAILED"));
  }
}
