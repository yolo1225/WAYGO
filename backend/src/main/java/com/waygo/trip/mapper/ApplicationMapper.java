package com.waygo.trip.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ApplicationMapper {
  Long lockSchedule(@Param("userId") long userId);

  List<Map<String, Object>> trip(@Param("tripId") long tripId);

  List<Map<String, Object>> tripSnapshot(@Param("tripId") long tripId);

  int reserveSeat(@Param("tripId") long tripId);

  List<Map<String, Object>> application(@Param("applicationId") long applicationId);

  List<Map<String, Object>> applicationSnapshot(@Param("applicationId") long applicationId);

  List<Map<String, Object>> findCurrent(@Param("tripId") long tripId, @Param("userId") long userId);

  List<Map<String, Object>> findParticipation(
      @Param("tripId") long tripId, @Param("userId") long userId);

  List<Map<String, Object>> findRejection(
      @Param("tripId") long tripId, @Param("userId") long userId);

  boolean blocked(@Param("one") long one, @Param("two") long two);

  List<Map<String, Object>> findIdempotency(
      @Param("userId") long userId, @Param("route") byte[] route, @Param("key") byte[] key);

  void deleteExpiredIdempotency(
      @Param("userId") long userId, @Param("route") byte[] route, @Param("key") byte[] key);

  void insertIdempotency(
      @Param("userId") long userId,
      @Param("route") byte[] route,
      @Param("key") byte[] key,
      @Param("digest") byte[] digest);

  void completeIdempotency(
      @Param("userId") long userId,
      @Param("route") byte[] route,
      @Param("key") byte[] key,
      @Param("status") int status,
      @Param("result") String result);

  List<Map<String, Object>> listForTrip(
      @Param("tripId") long tripId,
      @Param("status") Integer status,
      @Param("offset") int offset,
      @Param("limit") int limit);

  List<Map<String, Object>> listMine(
      @Param("userId") long userId,
      @Param("status") Integer status,
      @Param("offset") int offset,
      @Param("limit") int limit);

  List<Map<String, Object>> conflicts(@Param("userId") long userId, @Param("tripId") long tripId);

  List<Map<String, Object>> conflictingApplications(
      @Param("userId") long userId, @Param("tripId") long tripId);

  long createEvent(@Param("type") String type, @Param("aggregateId") long aggregateId);

  void notify(
      @Param("recipientId") long recipientId,
      @Param("tripId") long tripId,
      @Param("applicationId") long applicationId,
      @Param("eventId") long eventId,
      @Param("kind") String kind);

  int create(
      @Param("tripId") long tripId, @Param("userId") long userId, @Param("note") String note);

  void pointCurrent(
      @Param("tripId") long tripId,
      @Param("userId") long userId,
      @Param("applicationId") long applicationId);

  int change(
      @Param("applicationId") long applicationId,
      @Param("status") int status,
      @Param("reason") Integer reason);

  void removeCurrent(@Param("applicationId") long applicationId);

  void rejectFlag(
      @Param("tripId") long tripId,
      @Param("userId") long userId,
      @Param("applicationId") long applicationId);

  int createParticipation(
      @Param("tripId") long tripId,
      @Param("userId") long userId,
      @Param("applicationId") long applicationId);

  long lastInsertedId();

  void pointParticipation(
      @Param("tripId") long tripId,
      @Param("userId") long userId,
      @Param("participationId") long participationId);

  void createGroupIfNeeded(@Param("tripId") long tripId);

  void addCurrentGroupMembers(@Param("tripId") long tripId);

  List<Map<String, Object>> participation(@Param("participationId") long participationId);

  int endParticipation(@Param("participationId") long participationId, @Param("reason") int reason);

  int releaseSeat(@Param("participationId") long participationId);

  int releaseSeatByTrip(@Param("tripId") long tripId);

  int removeCurrentParticipation(@Param("participationId") long participationId);

  int revokeGroupMembership(@Param("participationId") long participationId);

  long createLifecycleEvent(@Param("type") String type, @Param("aggregateId") long aggregateId);

  void createLifecycleNotification(
      @Param("recipientId") long recipientId,
      @Param("tripId") long tripId,
      @Param("eventId") long eventId,
      @Param("kind") String kind);
}
