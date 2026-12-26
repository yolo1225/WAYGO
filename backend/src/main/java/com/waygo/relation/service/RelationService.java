package com.waygo.relation.service;

import com.waygo.relation.dto.PairState;
import com.waygo.relation.dto.RelationshipResponse;

public interface RelationService {
  RelationshipResponse relationship(long actor, long target);

  void follow(long actor, long target, boolean following);

  PairState lockPair(long actor, long target);

  PairState lockBlockPair(long actor, long target);

  void consume(PairState pair, long actor);
}
