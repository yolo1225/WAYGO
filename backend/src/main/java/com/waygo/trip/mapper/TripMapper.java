package com.waygo.trip.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TripMapper {
  List<Map<String, Object>> listPlaces(
      @Param("q") String q, @Param("limit") int limit, @Param("offset") int offset);

  Long ownerId(@Param("tripId") long tripId);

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

  List<Map<String, Object>> findTripForUpdate(@Param("tripId") long tripId);

  int updatePaused(
      @Param("tripId") long tripId,
      @Param("paused") boolean paused,
      @Param("version") long version);

  int cancelTrip(@Param("tripId") long tripId, @Param("version") long version);

  int updateTripFields(
      @Param("tripId") long tripId,
      @Param("version") long version,
      @Param("fields") Map<String, Object> fields);

  int canListMembers(@Param("tripId") long tripId, @Param("userId") long userId);

  List<Map<String, Object>> listMembers(
      @Param("tripId") long tripId,
      @Param("userId") long userId,
      @Param("limit") int limit,
      @Param("offset") int offset);

  List<Map<String, Object>> currentMembers(@Param("tripId") long tripId);

  List<Map<String, Object>> pendingApplications(@Param("tripId") long tripId);

  int terminateApplication(@Param("applicationId") long applicationId, @Param("reason") int reason);

  int removeCurrentApplication(@Param("applicationId") long applicationId);

  int endTripParticipations(@Param("tripId") long tripId, @Param("reason") int reason);

  int removeTripCurrentParticipations(@Param("tripId") long tripId);

  long createLifecycleEvent(@Param("type") String type, @Param("aggregateId") long aggregateId);

  void createLifecycleNotification(
      @Param("recipientId") long recipientId,
      @Param("tripId") long tripId,
      @Param("eventId") long eventId,
      @Param("kind") String kind);

  void createContactLifecycleNotification(
      @Param("recipientId") long recipientId,
      @Param("tripId") long tripId,
      @Param("eventId") long eventId,
      @Param("kind") String kind,
      @Param("requestId") long requestId,
      @Param("cardId") Long cardId);

  List<Map<String, Object>> listNotifications(
      @Param("userId") long userId,
      @Param("unreadOnly") boolean unreadOnly,
      @Param("beforeId") Long beforeId,
      @Param("limit") int limit);

  int unreadNotificationCount(@Param("userId") long userId);

  List<Map<String, Object>> notificationReadState(
      @Param("userId") long userId, @Param("notificationId") long notificationId);

  int markNotificationRead(
      @Param("userId") long userId, @Param("notificationId") long notificationId);

  int markNotificationsReadThrough(
      @Param("userId") long userId, @Param("throughId") long throughId);

  List<Long> findDueTripIds(@Param("now") java.sql.Timestamp now, @Param("limit") int limit);

  int expireTrip(@Param("tripId") long tripId, @Param("now") java.sql.Timestamp now);

  int invalidateContacts(@Param("tripId") long tripId, @Param("reason") int reason);
}
