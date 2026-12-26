package com.waygo.operations.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ReportAdminMapper {
  List<Map<String, Object>> queue(
      @Param("status") Integer status,
      @Param("assignee") Long assignee,
      @Param("unassigned") Boolean unassigned,
      @Param("before") Long before,
      @Param("limit") int limit);

  List<Map<String, Object>> handlers(@Param("after") Long after, @Param("limit") int limit);

  List<Map<String, Object>> lock(@Param("id") long id);

  Long assignee(@Param("id") long id);

  void assign(@Param("id") long id, @Param("handler") long handler, @Param("actor") long actor);

  void action(
      @Param("id") long id,
      @Param("actor") long actor,
      @Param("action") String action,
      @Param("note") String note,
      @Param("result") String result,
      @Param("assignee") Long assignee);

  void audit(
      @Param("id") long id,
      @Param("actor") long actor,
      @Param("action") String action,
      @Param("summary") String summary);

  List<Map<String, Object>> evidence(@Param("id") long id);

  List<Map<String, Object>> actions(@Param("id") long id);

  void transition(
      @Param("id") long id, @Param("status") int status, @Param("result") String result);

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
}
