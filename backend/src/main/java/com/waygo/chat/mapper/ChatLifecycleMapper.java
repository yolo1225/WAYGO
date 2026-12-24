package com.waygo.chat.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ChatLifecycleMapper {
  int revokeParticipation(@Param("participationId") long participationId);
}
