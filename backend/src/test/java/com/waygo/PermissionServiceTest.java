package com.waygo;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.waygo.identity.mapper.AuthMapper;
import com.waygo.identity.service.impl.PermissionServiceImpl;
import com.waygo.platform.exception.ApiError;
import java.util.List;
import org.junit.jupiter.api.Test;

class PermissionServiceTest {
  @Test
  void operatorRoleIsCheckedLiveAndNotImpliedByPlacePermission() {
    var mapper = mock(AuthMapper.class);
    var service = new PermissionServiceImpl(mapper);
    when(mapper.roles(11)).thenReturn(List.of("operator"), List.of());
    service.requireRole(11, "operator");
    assertThatThrownBy(() -> service.requireRole(11, "operator")).isInstanceOf(ApiError.class);
    verify(mapper, times(2)).roles(11);
    verify(mapper, never()).permissions(11);
  }

  @Test
  void checksLivePermissionsWithoutCachingOrImplyingOtherPermissions() {
    var mapper = mock(AuthMapper.class);
    var service = new PermissionServiceImpl(mapper);
    when(mapper.permissions(11))
        .thenReturn(List.of("REPORT_ASSIGN"), List.of("REPORT_ASSIGN"), List.of());
    assertThat(service.has(11, "REPORT_ASSIGN")).isTrue();
    assertThatThrownBy(() -> service.require(11, "REPORT_HANDLE"))
        .isInstanceOfSatisfying(ApiError.class, error -> assertThat(error.status()).isEqualTo(403));
    assertThat(service.has(11, "REPORT_ASSIGN")).isFalse();
    verify(mapper, times(3)).permissions(11);
  }
}
