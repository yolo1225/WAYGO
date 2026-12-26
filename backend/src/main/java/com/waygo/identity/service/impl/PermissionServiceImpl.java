package com.waygo.identity.service.impl;

import com.waygo.identity.mapper.AuthMapper;
import com.waygo.identity.service.PermissionService;
import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import org.springframework.stereotype.Service;

@Service
public class PermissionServiceImpl implements PermissionService {
  private final AuthMapper mapper;

  public PermissionServiceImpl(AuthMapper mapper) {
    this.mapper = mapper;
  }

  @Override
  public boolean has(long userId, String permission) {
    return mapper.permissions(userId).contains(permission);
  }

  @Override
  public void require(long userId, String permission) {
    if (!has(userId, permission))
      throw new ApiError(ApiStatus.FORBIDDEN, "FORBIDDEN", "当前账号没有此管理权限");
  }

  @Override
  public void requireRole(long userId, String role) {
    if (!mapper.roles(userId).contains(role))
      throw new ApiError(ApiStatus.FORBIDDEN, "FORBIDDEN", "当前账号没有此运营角色");
  }
}
