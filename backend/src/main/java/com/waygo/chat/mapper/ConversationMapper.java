package com.waygo.chat.mapper;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ConversationMapper {
  Long lockAccountChanges();

  boolean inactive(@Param("one") long one, @Param("two") long two);

  List<Map<String, Object>> reportMessage(@Param("messageId") long messageId);

  List<Map<String, Object>> reportVisible(
      @Param("id") long id,
      @Param("user") long user,
      @Param("first") long first,
      @Param("seq") long seq);

  List<Map<String, Object>> reportContext(
      @Param("id") long id,
      @Param("user") long user,
      @Param("first") long first,
      @Param("edge") long edge,
      @Param("forward") boolean forward,
      @Param("limit") int limit);

  List<Map<String, Object>> conversation(@Param("id") long id);

  List<Map<String, Object>> lockConversation(@Param("id") long id);

  List<Map<String, Object>> trip(@Param("id") long id);

  List<Map<String, Object>> lockTrip(@Param("id") long id);

  List<Map<String, Object>> membership(@Param("id") long id, @Param("user") long user);

  List<Map<String, Object>> list(@Param("user") long user);

  List<Map<String, Object>> members(@Param("id") long id);

  void createDirect(
      @Param("pair") long pair, @Param("trip") long trip, @Param("now") Timestamp now);

  Long directId(@Param("pair") long pair);

  void createGroup(@Param("trip") long trip, @Param("now") Timestamp now);

  Long groupId(@Param("trip") long trip);

  List<Map<String, Object>> missingMembers(@Param("trip") long trip);

  void addMember(
      @Param("participation") long participation,
      @Param("trip") long trip,
      @Param("user") long user,
      @Param("conversation") long conversation,
      @Param("first") long first);

  void bump(@Param("id") long id);

  void insertMessage(
      @Param("id") long id,
      @Param("seq") long seq,
      @Param("user") long user,
      @Param("clientId") byte[] clientId,
      @Param("digest") byte[] digest,
      @Param("text") String text,
      @Param("now") Timestamp now);

  void insertSystem(
      @Param("id") long id,
      @Param("seq") long seq,
      @Param("code") String code,
      @Param("reference") long reference,
      @Param("now") Timestamp now);

  List<Map<String, Object>> retry(
      @Param("id") long id, @Param("user") long user, @Param("clientId") byte[] clientId);

  List<Map<String, Object>> messages(
      @Param("id") long id,
      @Param("user") long user,
      @Param("first") long first,
      @Param("edge") long edge,
      @Param("forward") boolean forward,
      @Param("limit") int limit);

  List<Map<String, Object>> message(
      @Param("id") long id,
      @Param("user") long user,
      @Param("first") long first,
      @Param("seq") long seq);

  List<Map<String, Object>> latest(
      @Param("id") long id, @Param("user") long user, @Param("first") long first);

  long unread(
      @Param("id") long id,
      @Param("user") long user,
      @Param("first") long first,
      @Param("read") long read);

  Long directRead(@Param("id") long id, @Param("user") long user);

  Long groupRead(@Param("participation") long participation);

  void markDirect(long id, long user, long seq);

  void markGroup(long participation, long seq);

  List<Map<String, Object>> participation(long participation);

  int revoke(long participation, Timestamp now);

  void hideBlockedRecipients(
      @Param("id") long id, @Param("seq") long seq, @Param("user") long user);
}
