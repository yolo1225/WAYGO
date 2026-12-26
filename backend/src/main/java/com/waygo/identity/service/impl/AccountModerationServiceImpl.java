package com.waygo.identity.service.impl;

import com.waygo.identity.dto.AccountStatusChanged;
import com.waygo.identity.mapper.AuthMapper;
import com.waygo.identity.service.AccountModerationService;
import com.waygo.identity.service.PermissionService;
import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountModerationServiceImpl implements AccountModerationService {
  private static final int ACTIVE = 1;
  private static final int DISABLED = 2;
  private final AuthMapper mapper;
  private final PermissionService permissions;
  private final ApplicationEventPublisher events;

  public AccountModerationServiceImpl(
      AuthMapper mapper, PermissionService permissions, ApplicationEventPublisher events) {
    this.mapper = mapper;
    this.permissions = permissions;
    this.events = events;
  }

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void lockChanges(long actor) {
    mapper.lockManagementGuard();
    permissions.require(actor, "USER_MANAGE");
  }

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public boolean setStatus(long actor, long target, int status) {
    if (status != ACTIVE && status != DISABLED
        || target < 1
        || actor == target && status == DISABLED)
      throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "不能停用本人或设置无效状态");
    // Serialize all changes before rechecking the actor and the final active manager.
    mapper.lockManagementGuard();
    permissions.require(actor, "USER_MANAGE");
    Integer previous = mapper.lockAccountStatus(target);
    if (previous == null) throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "用户不存在");
    if (previous == status) return false;
    if (status == DISABLED
        && permissions.has(target, "USER_MANAGE")
        && mapper.activeManagerCount() <= 1)
      throw new ApiError(ApiStatus.CONFLICT, "STATE_CHANGED", "不能停用最后一名正常用户管理员");
    mapper.setAccountStatus(target, status);
    if (status == DISABLED) mapper.deleteUserSessions(target);
    events.publishEvent(new AccountStatusChanged(target, status == DISABLED));
    return true;
  }

  @Override
  public boolean active(long userId) {
    return Integer.valueOf(ACTIVE).equals(mapper.accountStatus(userId));
  }
}
