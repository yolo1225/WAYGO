package com.waygo.trip.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TripMapper {
  Long lockSchedule(@Param("userId") long userId);

  List<Map<String, Object>> findDraft(@Param("userId") long userId, @Param("draftId") long draftId);

  List<Map<String, Object>> listDrafts(
      @Param("userId") long userId, @Param("limit") int limit, @Param("offset") int offset);

  List<Map<String, Object>> listMyTrips(
      @Param("userId") long userId,
      @Param("role") String role,
      @Param("scope") String scope,
      @Param("limit") int limit,
      @Param("offset") int offset);

  int insertDraft(@Param("userId") long userId, @Param("payload") String payload);

  long lastInsertedId();

  int updateDraft(
      @Param("userId") long userId,
      @Param("draftId") long draftId,
      @Param("version") long version,
      @Param("payload") String payload);

  int deleteDraft(@Param("userId") long userId, @Param("draftId") long draftId);

  int deleteDraftAtVersion(
      @Param("userId") long userId, @Param("draftId") long draftId, @Param("version") long version);

  int insertTrip(@Param("userId") long userId, @Param("fields") Map<String, Object> fields);

  List<Map<String, Object>> findTrip(
      @Param("tripId") long tripId, @Param("viewerId") long viewerId);

  List<Map<String, Object>> findPlace(@Param("placeId") long placeId);

  List<Map<String, Object>> findTimeConflict(
      @Param("userId") long userId,
      @Param("departureStart") java.sql.Timestamp departureStart,
      @Param("departureEnd") java.sql.Timestamp departureEnd);

  void insertOwnerParticipation(@Param("tripId") long tripId, @Param("userId") long userId);

  void insertCurrentParticipation(@Param("tripId") long tripId, @Param("userId") long userId);

  List<Map<String, Object>> listTrips(
      @Param("viewerId") long viewerId,
      @Param("origin") String origin,
      @Param("destination") String destination,
      @Param("date") String date,
      @Param("from") java.sql.Timestamp from,
      @Param("to") java.sql.Timestamp to,
      @Param("travelMode") Integer travelMode,
      @Param("minSeats") Integer minSeats,
      @Param("sort") String sort,
      @Param("limit") int limit,
      @Param("offset") int offset);

  List<Map<String, Object>> findIdempotency(
      @Param("userId") long userId, @Param("routeKey") byte[] routeKey, @Param("key") byte[] key);

  int deleteExpiredIdempotency(
      @Param("userId") long userId, @Param("routeKey") byte[] routeKey, @Param("key") byte[] key);

  void insertIdempotency(
      @Param("userId") long userId,
      @Param("routeKey") byte[] routeKey,
      @Param("key") byte[] key,
      @Param("digest") byte[] digest,
      @Param("status") int status,
      @Param("summary") String summary);
}
