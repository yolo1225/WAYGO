package com.waygo;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.waygo.events.service.ReportNotificationService;
import com.waygo.identity.service.PermissionService;
import com.waygo.operations.mapper.ReportAdminMapper;
import com.waygo.operations.service.impl.ReportAdminServiceImpl;
import com.waygo.platform.exception.ApiError;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class ReportAdminServiceTest {
  private final ReportAdminMapper mapper = mock(ReportAdminMapper.class);
  private final PermissionService permissions = mock(PermissionService.class);
  private final ReportNotificationService notifications = mock(ReportNotificationService.class);
  private final ObjectMapper json = new ObjectMapper();
  private final ReportAdminServiceImpl service =
      new ReportAdminServiceImpl(mapper, permissions, notifications, json);

  @Test
  void missingPermissionStopsBeforeQueryingCasesOrEvidence() {
    doThrow(new ApiError(403, "FORBIDDEN", "denied"))
        .when(permissions)
        .require(11, "REPORT_HANDLE");
    assertThatThrownBy(() -> service.detail(11, 71)).isInstanceOf(ApiError.class);
    verifyNoInteractions(mapper, notifications);
  }

  @Test
  void sameHandlerAssignmentDoesNotCreateDuplicateHistoryOrAudit() {
    when(mapper.lock(71)).thenReturn(List.of(Map.of("id", 71L, "status", 1)));
    when(permissions.has(12, "REPORT_HANDLE")).thenReturn(true);
    when(mapper.assignee(71)).thenReturn(12L);
    assertThat(service.assign(11, 71, json.valueToTree(Map.of("adminId", "12"))).assigneeId())
        .isEqualTo("12");
    verify(mapper, never()).assign(anyLong(), anyLong(), anyLong());
    verify(mapper, never()).audit(anyLong(), anyLong(), anyString(), anyString());
    verifyNoInteractions(notifications);
  }

  @Test
  void evidenceIsNotQueriedWhenAuditFails() {
    when(mapper.lock(71)).thenReturn(List.of(Map.of("id", 71L, "status", 1)));
    when(mapper.assignee(71)).thenReturn(11L);
    doThrow(new IllegalStateException("audit failed"))
        .when(mapper)
        .audit(eq(71L), eq(11L), eq("READ_EVIDENCE"), anyString());
    assertThatThrownBy(() -> service.detail(11, 71)).isInstanceOf(IllegalStateException.class);
    verify(mapper, never()).evidence(anyLong());
    verify(mapper, never()).actions(anyLong());
  }

  @Test
  void oldHandlerLosesAccessBeforeRetryIdempotencyLookup() {
    when(mapper.lock(71)).thenReturn(List.of(Map.of("id", 71L, "status", 2)));
    when(mapper.assignee(71)).thenReturn(12L);
    assertThatThrownBy(
            () -> service.act(11, 71, json.valueToTree(Map.of("action", "START")), "same-key"))
        .isInstanceOfSatisfying(ApiError.class, e -> assertThat(e.status()).isEqualTo(404));
    verify(mapper, never()).reserve(anyLong(), any(), any(), any());
    verifyNoInteractions(notifications);
  }
}
