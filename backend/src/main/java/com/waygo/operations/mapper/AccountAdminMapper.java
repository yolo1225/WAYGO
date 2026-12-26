package com.waygo.operations.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AccountAdminMapper {
  List<Map<String, Object>> trips(
      @Param("id") Long id,
      @Param("owner") Long owner,
      @Param("status") String status,
      @Param("now") java.sql.Timestamp now,
      @Param("before") Long before,
      @Param("limit") int limit);

  void tripAudit(
      @Param("actor") long actor, @Param("target") long target, @Param("reason") String reason);

  List<Map<String, Object>> list(
      @Param("id") Long id,
      @Param("status") Integer status,
      @Param("before") Long before,
      @Param("limit") int limit);

  void reserve(
      @Param("actor") long actor,
      @Param("route") byte[] route,
      @Param("key") byte[] key,
      @Param("digest") byte[] digest);

  List<Map<String, Object>> replay(
      @Param("actor") long actor, @Param("route") byte[] route, @Param("key") byte[] key);

  void resetExpired(
      @Param("actor") long actor,
      @Param("route") byte[] route,
      @Param("key") byte[] key,
      @Param("digest") byte[] digest);

  void complete(
      @Param("actor") long actor,
      @Param("route") byte[] route,
      @Param("key") byte[] key,
      @Param("summary") String summary);

  void audit(
      @Param("actor") long actor,
      @Param("target") long target,
      @Param("reason") String reason,
      @Param("summary") String summary);
}
