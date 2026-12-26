package com.waygo.identity.service;

public interface PermissionService {
  boolean has(long userId, String permission);

  void require(long userId, String permission);

  void requireRole(long userId, String role);
}
