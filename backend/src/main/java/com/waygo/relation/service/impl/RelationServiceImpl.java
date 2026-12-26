package com.waygo.relation.service.impl;

import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import com.waygo.relation.dto.PairState;
import com.waygo.relation.dto.RelationshipChanged;
import com.waygo.relation.dto.RelationshipResponse;
import com.waygo.relation.mapper.RelationMapper;
import com.waygo.relation.service.RelationService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RelationServiceImpl implements RelationService {
  private final RelationMapper mapper;
  private final ApplicationEventPublisher events;

  public RelationServiceImpl(RelationMapper mapper, ApplicationEventPublisher events) {
    this.mapper = mapper;
    this.events = events;
  }

  @Override
  public RelationshipResponse relationship(long actor, long target) {
    if (!mapper.exists(target) || mapper.inactive(actor, target) || mapper.blocked(actor, target))
      throw missing();
    boolean following = mapper.follows(actor, target), followedBy = mapper.follows(target, actor);
    return new RelationshipResponse(
        Long.toString(target), following, followedBy, following && followedBy);
  }

  @Override
  @Transactional
  public void follow(long actor, long target, boolean following) {
    PairState pair = lockPair(actor, target);
    if (pair.blocked()) throw missing();
    if (following) mapper.follow(actor, target);
    else mapper.unfollow(actor, target);
    events.publishEvent(new RelationshipChanged(actor, target));
  }

  @Override
  @Transactional
  public PairState lockPair(long actor, long target) {
    return lockPairInternal(actor, target, true);
  }

  @Override
  @Transactional
  public PairState lockBlockPair(long actor, long target) {
    return lockPairInternal(actor, target, false);
  }

  private PairState lockPairInternal(long actor, long target, boolean requireActive) {
    if (actor == target || target < 1)
      throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "不能操作自己或无效用户");
    mapper.lockAccountChanges();
    if (!mapper.exists(target) || requireActive && mapper.inactive(actor, target)) throw missing();
    long low = Math.min(actor, target), high = Math.max(actor, target);
    mapper.ensurePair(low, high);
    var row = mapper.lockPair(low, high).getFirst();
    return new PairState(
        ((Number) row.get("id")).longValue(),
        low,
        high,
        ((Number) row.get(actor == low ? "low_dm_used" : "high_dm_used")).intValue(),
        mapper.follows(actor, target) && mapper.follows(target, actor),
        mapper.blocked(actor, target));
  }

  @Override
  @Transactional
  public void consume(PairState pair, long actor) {
    if (pair.blocked()) throw missing();
    if (pair.mutual()) return;
    if (!com.waygo.relation.domain.DirectAllowanceRules.canConsume(pair.used(), pair.mutual()))
      throw new ApiError(ApiStatus.CONFLICT, "DM_LIMIT_REACHED", "私信额度已用完，互相关注后可继续沟通");
    mapper.consume(pair.pairId(), actor == pair.lowUserId());
  }

  private static ApiError missing() {
    return new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "用户不可见");
  }
}
