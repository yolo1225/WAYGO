package com.waygo.contact.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ContactLifecycleMapper {
  void invalidateAccountRequests(@Param("user") long user);

  void invalidateAccountCards(@Param("user") long user);

  void deleteAccountSecrets(@Param("user") long user);

  int invalidateContacts(@Param("tripId") long tripId, @Param("reason") int reason);

  int invalidateRequestsForTrip(@Param("tripId") long tripId);

  int invalidateParticipation(@Param("participationId") long participationId);

  int invalidateRequestsForParticipation(@Param("participationId") long participationId);

  void invalidatePairCards(@Param("first") long first, @Param("second") long second);

  void deletePairSecrets(@Param("first") long first, @Param("second") long second);

  void invalidatePairRequests(@Param("first") long first, @Param("second") long second);
}
