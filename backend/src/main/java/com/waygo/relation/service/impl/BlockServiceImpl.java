package com.waygo.relation.service.impl;

import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import com.waygo.relation.dto.BlockPage;
import com.waygo.relation.dto.RelationshipChanged;
import com.waygo.relation.mapper.RelationMapper;
import com.waygo.relation.service.BlockEffect;
import com.waygo.relation.service.BlockService;
import com.waygo.relation.service.RelationService;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BlockServiceImpl implements BlockService {
  private static final int MAX_PAGE_SIZE = 100;
  private static final int UNBLOCK_ACTION = 2;
  private final RelationMapper mapper;
  private final RelationService relations;
  private final List<BlockEffect> effects;
  private final ApplicationEventPublisher events;

  public BlockServiceImpl(
      RelationMapper mapper,
      RelationService relations,
      List<BlockEffect> effects,
      ApplicationEventPublisher events) {
    this.mapper = mapper;
    this.relations = relations;
    this.effects = effects;
    this.events = events;
  }

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void setBlocked(long actor, long target, boolean blocked) {
    if (actor == target || target < 1) throw invalid();
    if (!mapper.exists(target)) throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "用户不存在");
    mapper.lockAccountChanges();
    for (var effect : effects) effect.prepare(actor, target);
    relations.lockBlockPair(actor, target);
    if (mapper.ownBlock(actor, target) == blocked) return;
    if (blocked) {
      mapper.block(actor, target);
      mapper.unfollow(actor, target);
      mapper.unfollow(target, actor);
      for (var effect : effects) effect.invalidate(actor, target);
    } else mapper.unblock(actor, target);
    mapper.recordBlock(actor, target, blocked ? 1 : UNBLOCK_ACTION);
    events.publishEvent(new RelationshipChanged(actor, target));
  }

  @Override
  public BlockPage list(long actor, int limit, String cursor) {
    if (limit < 1 || limit > MAX_PAGE_SIZE) throw invalid();
    String prefix = "blocks:" + actor + ":";
    Long before = null;
    if (cursor != null) {
      try {
        String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        if (!decoded.startsWith(prefix)) throw new IllegalArgumentException();
        before = Long.parseLong(decoded.substring(prefix.length()));
        if (before < 1) throw new IllegalArgumentException();
      } catch (IllegalArgumentException error) {
        throw invalid();
      }
    }
    var rows = mapper.blocks(actor, before, limit + 1);
    boolean more = rows.size() > limit;
    var page = rows.subList(0, Math.min(limit, rows.size()));
    String next =
        more
            ? Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(
                    (prefix + page.getLast().get("id")).getBytes(StandardCharsets.UTF_8))
            : null;
    return new BlockPage(
        page.stream()
            .map(
                row -> {
                  Object date = row.get("created_at");
                  String time =
                      date instanceof Timestamp t
                          ? t.toInstant().toString()
                          : ((LocalDateTime) date).toInstant(ZoneOffset.UTC).toString();
                  return new BlockPage.Item(
                      String.valueOf(row.get("target_id")), (String) row.get("nickname"), time);
                })
            .toList(),
        next);
  }

  private static ApiError invalid() {
    return new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "拉黑或分页参数无效");
  }
}
