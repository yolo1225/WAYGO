package com.waygo.operations.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PlaceAdminMapper {
  List<Map<String, Object>> list(
      @Param("q") String q,
      @Param("enabled") Boolean enabled,
      @Param("before") Long before,
      @Param("limit") int limit);

  List<Map<String, Object>> lock(@Param("id") long id);

  void create(@Param("name") String name, @Param("search") String search);

  long lastId();

  void complete(
      @Param("actor") long actor,
      @Param("route") byte[] route,
      @Param("key") byte[] key,
      @Param("status") int status,
      @Param("summary") String summary);

  void update(
      @Param("id") long id,
      @Param("name") String name,
      @Param("search") String search,
      @Param("enabled") boolean enabled);

  void audit(@Param("actor") long actor, @Param("id") long id, @Param("summary") String summary);
}
