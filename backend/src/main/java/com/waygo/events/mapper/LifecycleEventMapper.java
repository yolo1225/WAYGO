package com.waygo.events.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface LifecycleEventMapper {
  void createLifecycleEvent(@Param("type") String type, @Param("aggregateId") long aggregateId);

  long lastInsertedId();

  void createLifecycleNotification(
      @Param("recipientId") long recipientId,
      @Param("tripId") long tripId,
      @Param("eventId") long eventId,
      @Param("kind") String kind);

  void createContactNotification(
      @Param("recipientId") long recipientId,
      @Param("tripId") long tripId,
      @Param("eventId") long eventId,
      @Param("kind") String kind,
      @Param("requestId") long requestId,
      @Param("cardId") Long cardId);
}
