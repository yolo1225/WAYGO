package com.waygo.operations.mapper;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ReportMapper {
  void reserve(
      @Param("actor") long actor, @Param("key") byte[] key, @Param("digest") byte[] digest);

  List<Map<String, Object>> idempotency(@Param("actor") long actor, @Param("key") byte[] key);

  void resetExpired(
      @Param("actor") long actor, @Param("key") byte[] key, @Param("digest") byte[] digest);

  void complete(
      @Param("actor") long actor, @Param("key") byte[] key, @Param("summary") String summary);

  void insert(Map<String, Object> fields);

  void evidence(
      @Param("report") long report,
      @Param("position") int position,
      @Param("source") long source,
      @Param("snapshot") String snapshot);

  void tripFact(@Param("trip") long trip, @Param("now") Timestamp now);

  List<Map<String, Object>> list(
      @Param("actor") long actor,
      @Param("status") Integer status,
      @Param("before") Long before,
      @Param("limit") int limit);

  List<Map<String, Object>> detail(@Param("actor") long actor, @Param("id") long id);
}
