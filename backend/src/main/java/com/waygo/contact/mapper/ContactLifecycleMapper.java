package com.waygo.contact.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ContactLifecycleMapper {
  int invalidateContacts(@Param("tripId") long tripId, @Param("reason") int reason);

  int invalidateParticipation(@Param("participationId") long participationId);
}
