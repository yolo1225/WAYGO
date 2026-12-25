package com.waygo.relation.dto;

public record PairState(
    long pairId, long lowUserId, long highUserId, int used, boolean mutual, boolean blocked) {
  public Integer remainingDirectMessages() {
    return com.waygo.relation.domain.DirectAllowanceRules.remaining(used, mutual);
  }
}
