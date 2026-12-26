package com.waygo.relation.service;

/** Synchronous transaction participants. Preparation runs before the user-pair lock. */
public interface BlockEffect {
  default void prepare(long first, long second) {}

  void invalidate(long first, long second);
}
