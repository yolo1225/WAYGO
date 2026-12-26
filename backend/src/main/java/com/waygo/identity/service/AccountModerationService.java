package com.waygo.identity.service;

/** Transaction participant. Caller supplies management authorization, audit and idempotency. */
public interface AccountModerationService {
  void lockChanges(long actor);

  boolean setStatus(long actor, long target, int status);

  boolean active(long userId);
}
