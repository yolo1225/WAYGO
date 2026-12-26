package com.waygo.operations.mapper;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PilotStatisticsMapper {
  List<Map<String, Object>> cohort(
      @Param("from") Timestamp from, @Param("until") Timestamp until, @Param("now") Timestamp now);

  List<Map<String, Object>> participants(
      @Param("from") Timestamp from, @Param("until") Timestamp until);

  String coverageStart();
}
