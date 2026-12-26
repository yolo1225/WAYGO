package com.waygo.relation.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface RelationMapper {
  Long lockAccountChanges();

  boolean inactive(@Param("one") long one, @Param("two") long two);

  boolean exists(@Param("userId") long userId);

  void ensurePair(@Param("low") long low, @Param("high") long high);

  List<Map<String, Object>> lockPair(@Param("low") long low, @Param("high") long high);

  boolean follows(@Param("actor") long actor, @Param("target") long target);

  boolean blocked(@Param("actor") long actor, @Param("target") long target);

  void follow(@Param("actor") long actor, @Param("target") long target);

  void unfollow(@Param("actor") long actor, @Param("target") long target);

  void consume(@Param("pairId") long pairId, @Param("low") boolean low);

  boolean ownBlock(@Param("actor") long actor, @Param("target") long target);

  void block(@Param("actor") long actor, @Param("target") long target);

  void unblock(@Param("actor") long actor, @Param("target") long target);

  void recordBlock(
      @Param("actor") long actor, @Param("target") long target, @Param("action") int action);

  List<Map<String, Object>> blocks(
      @Param("actor") long actor, @Param("before") Long before, @Param("limit") int limit);
}
