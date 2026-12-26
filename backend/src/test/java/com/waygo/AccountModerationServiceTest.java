package com.waygo;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.waygo.identity.dto.AccountStatusChanged;
import com.waygo.identity.mapper.AuthMapper;
import com.waygo.identity.service.PermissionService;
import com.waygo.identity.service.impl.AccountModerationServiceImpl;
import com.waygo.platform.exception.ApiError;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

class AccountModerationServiceTest {
  private final AuthMapper mapper = mock(AuthMapper.class);
  private final PermissionService permissions = mock(PermissionService.class);
  private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
  private final AccountModerationServiceImpl service =
      new AccountModerationServiceImpl(mapper, permissions, events);

  @Test
  void selfDisableFailsBeforeLocksAndMutation() {
    assertThatThrownBy(() -> service.setStatus(11, 11, 2))
        .isInstanceOfSatisfying(ApiError.class, e -> assertThat(e.status()).isEqualTo(400));
    verifyNoInteractions(mapper, permissions, events);
  }

  @Test
  void guardAndLivePermissionCheckPrecedeLastManagerCheck() {
    when(mapper.lockAccountStatus(12)).thenReturn(1);
    when(permissions.has(12, "USER_MANAGE")).thenReturn(true);
    when(mapper.activeManagerCount()).thenReturn(1);
    assertThatThrownBy(() -> service.setStatus(11, 12, 2))
        .isInstanceOfSatisfying(
            ApiError.class, e -> assertThat(e.code()).isEqualTo("STATE_CHANGED"));
    var order = inOrder(mapper, permissions);
    order.verify(mapper).lockManagementGuard();
    order.verify(permissions).require(11, "USER_MANAGE");
    order.verify(mapper).lockAccountStatus(12);
    order.verify(permissions).has(12, "USER_MANAGE");
    order.verify(mapper).activeManagerCount();
    verify(mapper, never()).setAccountStatus(anyLong(), anyInt());
    verifyNoInteractions(events);
  }

  @Test
  void repeatedStateDoesNotRevokeSessionsOrPublishChange() {
    when(mapper.lockAccountStatus(12)).thenReturn(2);
    assertThat(service.setStatus(11, 12, 2)).isFalse();
    verify(mapper, never()).deleteUserSessions(anyLong());
    verify(mapper, never()).setAccountStatus(anyLong(), anyInt());
    verifyNoInteractions(events);
  }

  @Test
  void actualDisableDeletesSessionsAndPublishesTransactionalEvent() {
    when(mapper.lockAccountStatus(12)).thenReturn(1);
    assertThat(service.setStatus(11, 12, 2)).isTrue();
    var order = inOrder(mapper, events);
    order.verify(mapper).lockManagementGuard();
    order.verify(mapper).lockAccountStatus(12);
    order.verify(mapper).setAccountStatus(12, 2);
    order.verify(mapper).deleteUserSessions(12);
    order.verify(events).publishEvent(new AccountStatusChanged(12, true));
  }
}
