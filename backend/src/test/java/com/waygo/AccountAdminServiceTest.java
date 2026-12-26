package com.waygo;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.waygo.identity.service.AccountModerationService;
import com.waygo.identity.service.PermissionService;
import com.waygo.operations.mapper.AccountAdminMapper;
import com.waygo.operations.service.impl.AccountAdminServiceImpl;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class AccountAdminServiceTest {
  private final AccountAdminMapper mapper = mock(AccountAdminMapper.class);
  private final AccountModerationService accounts = mock(AccountModerationService.class);
  private final PermissionService permissions = mock(PermissionService.class);
  private final ObjectMapper json = new ObjectMapper();
  private final AccountAdminServiceImpl service =
      new AccountAdminServiceImpl(mapper, accounts, permissions, json);

  @Test
  void guardPrecedesIdempotencyAndAuditIsRequiredForActualChange() {
    prepare();
    when(accounts.setStatus(11, 12, 2)).thenReturn(true);
    var result =
        service.setStatus(
            11, 12, json.valueToTree(Map.of("status", "DISABLED", "reason", "  reason  ")), "key");
    assertThat(result.status()).isEqualTo("DISABLED");
    var order = inOrder(accounts, mapper);
    order.verify(accounts).lockChanges(11);
    order.verify(mapper).reserve(eq(11L), any(), any(), any());
    order.verify(mapper).replay(eq(11L), any(), any());
    order.verify(accounts).setStatus(11, 12, 2);
    order.verify(mapper).audit(eq(11L), eq(12L), eq("reason"), anyString());
    order.verify(mapper).complete(eq(11L), any(), any(), anyString());
  }

  @Test
  void noChangeDoesNotCreateStateChangeAudit() {
    prepare();
    service.setStatus(
        11, 12, json.valueToTree(Map.of("status", "DISABLED", "reason", "reason")), "key");
    verify(mapper, never()).audit(anyLong(), anyLong(), anyString(), anyString());
    verify(mapper).complete(eq(11L), any(), any(), anyString());
  }

  private void prepare() {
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
  }
}
