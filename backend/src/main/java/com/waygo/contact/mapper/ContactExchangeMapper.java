package com.waygo.contact.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ContactExchangeMapper {
  Long lockAccountChanges();

  boolean inactive(@Param("one") long one, @Param("two") long two);

  List<Map<String, Object>> lockTrip(@Param("tripId") long tripId);

  List<Map<String, Object>> currentParticipant(
      @Param("tripId") long tripId, @Param("userId") long userId);

  List<Map<String, Object>> lockPair(@Param("low") long low, @Param("high") long high);

  List<Map<String, Object>> activeRequest(
      @Param("tripId") long tripId, @Param("pairId") long pairId);

  void insertRequest(
      @Param("tripId") long tripId,
      @Param("pairId") long pairId,
      @Param("requester") long requester,
      @Param("recipient") long recipient,
      @Param("requesterParticipation") long requesterParticipation,
      @Param("recipientParticipation") long recipientParticipation);

  long lastInsertedId();

  List<Map<String, Object>> lockRequest(@Param("requestId") long requestId);

  List<Map<String, Object>> listRequests(
      @Param("userId") long userId,
      @Param("direction") String direction,
      @Param("status") Integer status,
      @Param("tripId") Long tripId,
      @Param("beforeId") Long beforeId,
      @Param("limit") int limit);

  List<Map<String, Object>> cards(@Param("requestId") long requestId);

  int decide(
      @Param("requestId") long requestId,
      @Param("userId") long userId,
      @Param("decision") int decision,
      @Param("status") int status);

  int close(@Param("requestId") long requestId);

  void insertCard(
      @Param("requestId") long requestId,
      @Param("senderId") long senderId,
      @Param("recipientId") long recipientId,
      @Param("kind") int kind);

  void insertSecret(
      @Param("cardId") long cardId,
      @Param("keyVersion") String keyVersion,
      @Param("nonce") byte[] nonce,
      @Param("ciphertext") byte[] ciphertext);

  List<Map<String, Object>> cardForRead(@Param("cardId") long cardId, @Param("userId") long userId);

  List<Map<String, Object>> lockCard(@Param("cardId") long cardId);

  int invalidateCard(@Param("cardId") long cardId, @Param("reason") int reason);

  int deleteSecret(@Param("cardId") long cardId);

  int blockExists(@Param("first") long first, @Param("second") long second);

  List<Map<String, Object>> requestSnapshot(@Param("requestId") long requestId);

  List<Map<String, Object>> cardSnapshot(@Param("cardId") long cardId);
}
