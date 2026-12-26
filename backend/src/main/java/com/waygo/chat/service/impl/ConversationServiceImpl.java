package com.waygo.chat.service.impl;

import com.waygo.chat.domain.ChatMessageRules;
import com.waygo.chat.domain.GroupChatRules;
import com.waygo.chat.domain.IdempotencyRules;
import com.waygo.chat.dto.*;
import com.waygo.chat.mapper.ConversationMapper;
import com.waygo.chat.service.ConversationService;
import com.waygo.platform.exception.*;
import com.waygo.relation.dto.PairState;
import com.waygo.relation.service.RelationService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConversationServiceImpl implements ConversationService {
  private static final int DIRECT_KIND = 1;
  private static final int GROUP_KIND = 2;
  private static final int TRIP_CANCELLED = 2;
  private final ConversationMapper mapper;
  private final RelationService relation;
  private final Clock clock;

  public ConversationServiceImpl(ConversationMapper mapper, RelationService relation, Clock clock) {
    this.mapper = mapper;
    this.relation = relation;
    this.clock = clock;
  }

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public ConversationIdResponse direct(long user, long target, Long trip) {
    if (user == target) throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "不能与自己私信");
    PairState p = relation.lockPair(user, target);
    if (p.blocked()) throw missing();
    if (!p.mutual() && trip == null)
      throw new ApiError(ApiStatus.FORBIDDEN, "FORBIDDEN", "陌生用户只能从可见行程开始咨询");
    mapper.createDirect(p.pairId(), trip == null ? 0 : trip, Timestamp.from(clock.instant()));
    Long conversationId = mapper.directId(p.pairId());
    if (conversationId == null)
      throw new ApiError(ApiStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "私信会话创建失败");
    return new ConversationIdResponse(Long.toString(conversationId));
  }

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public ConversationIdResponse consult(long user, long trip) {
    Map<String, Object> row = one(mapper.trip(trip));
    long owner = ((Number) row.get("owner_id")).longValue();
    if (((Number) row.get("status")).intValue() != DIRECT_KIND || owner == user)
      throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "行程不可咨询");
    return direct(user, owner, trip);
  }

  @Override
  public List<ConversationResponse> list(long user) {
    return mapper.list(user).stream()
        .map(r -> summary(user, ((Number) r.get("id")).longValue()))
        .toList();
  }

  @Override
  public ChatPage<ConversationResponse> listPage(long user, int limit, String cursor) {
    return page(list(user), limit, cursor, "list:" + user);
  }

  @Override
  public ChatPage<MemberResponse> membersPage(long user, long id, int limit, String cursor) {
    return page(members(user, id), limit, cursor, "members:" + user + ":" + id);
  }

  private static <T> ChatPage<T> page(List<T> items, int limit, String cursor, String binding) {
    try {
      ChatMessageRules.validatePage(null, null, limit);
      int offset = 0;
      String prefix = binding + ":" + limit + ":";
      if (cursor != null) {
        String value = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        if (!value.startsWith(prefix)) throw new IllegalArgumentException();
        offset = Integer.parseInt(value.substring(prefix.length()));
        if (offset < 0) throw new IllegalArgumentException();
      }
      int start = Math.min(offset, items.size());
      int end = start + Math.min(limit, items.size() - start);
      String next =
          end < items.size()
              ? Base64.getUrlEncoder()
                  .withoutPadding()
                  .encodeToString((prefix + end).getBytes(StandardCharsets.UTF_8))
              : null;
      return new ChatPage<>(items.subList(start, end), next);
    } catch (IllegalArgumentException error) {
      throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "分页参数无效");
    }
  }

  private ConversationResponse summary(long user, long id) {
    Map<String, Object> c = authorize(user, id);
    List<Map<String, Object>> m = mapper.membership(id, user);
    long first = m.isEmpty() ? 1 : ((Number) m.getFirst().get("first_visible_seq")).longValue();
    long read = readValue(id, user, m);
    Map<String, Object> last = mapper.latest(id, user, first).stream().findFirst().orElse(null);
    boolean direct = ((Number) c.get("kind")).intValue() == DIRECT_KIND;
    Integer remaining = null;
    boolean canSend;
    String reason = null;
    String writeUntil = null;
    if (direct) {
      long low = number(c, "low_user_id"), high = number(c, "high_user_id");
      PairState p = relation.lockBlockPair(user == low ? low : high, user == low ? high : low);
      remaining = p.remainingDirectMessages();
      boolean inactive = mapper.inactive(low, high);
      canSend = !inactive && !p.blocked() && (remaining == null || remaining > 0);
      if (inactive || p.blocked()) reason = "当前无法私信";
    } else {
      var trip = one(mapper.trip(number(c, "trip_id")));
      Instant deadline = instant(trip.get("departure_end")).plus(java.time.Duration.ofDays(1));
      canSend =
          GroupChatRules.canSend(
              mapper.members(id).size(),
              number(trip, "status") == TRIP_CANCELLED,
              clock.instant(),
              deadline);
      writeUntil = deadline.toString();
      if (!canSend) reason = "当前群聊仅可阅读，人数不足、行程已取消或已归档。";
    }
    return new ConversationResponse(
        Long.toString(id),
        direct ? "DIRECT" : "GROUP",
        c.get("trip_id") == null ? null : String.valueOf(c.get("trip_id")),
        direct
            ? Long.toString(
                user == number(c, "low_user_id")
                    ? number(c, "high_user_id")
                    : number(c, "low_user_id"))
            : null,
        direct ? "同行私信" : "行程群聊",
        mapper.unread(id, user, first, read),
        last == null ? null : message(last, id),
        canSend,
        remaining,
        reason,
        writeUntil);
  }

  private long readValue(long id, long user, List<Map<String, Object>> m) {
    Long r =
        m.isEmpty()
            ? mapper.directRead(id, user)
            : mapper.groupRead(((Number) m.getFirst().get("participation_id")).longValue());
    return r == null ? 0 : r;
  }

  private MessageResponse message(Map<String, Object> r, long id) {
    return new MessageResponse(
        String.valueOf(r.get("id")),
        Long.toString(id),
        String.valueOf(r.get("seq_no")),
        r.get("sender_id") == null ? null : String.valueOf(r.get("sender_id")),
        ((Number) r.get("kind")).intValue() == DIRECT_KIND ? "TEXT" : "SYSTEM",
        r.get("client_message_id") == null
            ? null
            : (r.get("client_message_id") instanceof byte[] bytes
                ? new String(bytes, StandardCharsets.UTF_8)
                : String.valueOf(r.get("client_message_id"))),
        (String) r.get("body"),
        (String) r.get("system_code"),
        instant(r.get("created_at")).toString());
  }

  @Override
  public ChatPage<MessageResponse> messages(
      long user, long id, Long before, Long after, int limit) {
    return messages(user, id, before, after, limit, null);
  }

  private Map<String, Object> authorize(long user, long id) {
    var row = one(mapper.conversation(id));
    if (number(row, "kind") == DIRECT_KIND) {
      long low = number(row, "low_user_id"), high = number(row, "high_user_id");
      if (user != low && user != high) throw missing();
    } else if (mapper.membership(id, user).isEmpty()) throw missing();
    return row;
  }

  @Override
  public boolean canRead(long user, long id) {
    try {
      authorize(user, id);
      return true;
    } catch (ApiError error) {
      if (error.status() == ApiStatus.NOT_FOUND) return false;
      throw error;
    }
  }

  @Override
  public boolean canReceive(long user, long id, long seq) {
    if (mapper.inactive(user, user)) return false;
    if (!canRead(user, id)) return false;
    var membership = mapper.membership(id, user);
    long first = membership.isEmpty() ? 1 : number(membership.getFirst(), "first_visible_seq");
    return !mapper.message(id, user, first, seq).isEmpty();
  }

  @Override
  public ChatPage<MessageResponse> messages(
      long user, long id, Long before, Long after, int limit, String cursor) {
    try {
      ChatMessageRules.validatePage(before, after, limit);
    } catch (IllegalArgumentException e) {
      throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", e.getMessage());
    }
    authorize(user, id);
    List<Map<String, Object>> m = mapper.membership(id, user);
    long first = m.isEmpty() ? 1 : ((Number) m.getFirst().get("first_visible_seq")).longValue();
    boolean forward = after != null;
    long edge = before != null ? before : (after == null ? Long.MAX_VALUE : after);
    String binding = user + ":" + id + ":" + forward + ":" + (forward ? after : 0) + ":" + limit;
    if (cursor != null) {
      try {
        String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        int separator = decoded.lastIndexOf(':');
        if (!decoded.substring(0, separator).equals(binding)) throw new IllegalArgumentException();
        long nextEdge = Long.parseLong(decoded.substring(separator + 1));
        if (!forward && before != null && before != nextEdge) throw new IllegalArgumentException();
        edge = nextEdge;
      } catch (IllegalArgumentException | IndexOutOfBoundsException error) {
        throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "消息游标无效");
      }
    }
    var rows = new ArrayList<>(mapper.messages(id, user, first, edge, forward, limit + 1));
    boolean more = rows.size() > limit;
    if (more) rows.removeLast();
    String next =
        more
            ? Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(
                    (binding + ":" + rows.getLast().get("seq_no")).getBytes(StandardCharsets.UTF_8))
            : null;
    if (!forward) java.util.Collections.reverse(rows);
    var out = rows.stream().map(r -> message(r, id)).toList();
    return new ChatPage<>(out, next);
  }

  @Override
  @Transactional
  public ReadResponse read(long user, long id, long seq) {
    authorize(user, id);
    var m = mapper.membership(id, user);
    long first = m.isEmpty() ? 1 : number(m.getFirst(), "first_visible_seq");
    if (seq < first || mapper.message(id, user, first, seq).isEmpty())
      throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "读取位置无效");
    if (m.isEmpty()) mapper.markDirect(id, user, seq);
    else mapper.markGroup(((Number) m.getFirst().get("participation_id")).longValue(), seq);
    long persisted = readValue(id, user, m);
    return new ReadResponse(Long.toString(persisted), mapper.unread(id, user, first, persisted));
  }

  @Override
  public List<MemberResponse> members(long user, long id) {
    var row = authorize(user, id);
    if (number(row, "kind") == DIRECT_KIND)
      throw new ApiError(ApiStatus.CONFLICT, "STATE_CHANGED", "私信没有群成员列表");
    return mapper.members(id).stream()
        .map(
            x ->
                new MemberResponse(
                    String.valueOf(x.get("user_id")),
                    hiddenNickname(user, x),
                    String.valueOf(x.get("role"))))
        .toList();
  }

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public MessageResponse send(long user, long id, String clientId, String text) {
    mapper.lockAccountChanges();
    if (mapper.inactive(user, user))
      throw new ApiError(ApiStatus.UNAUTHORIZED, "AUTH_REQUIRED", "账号不可用");
    if (!ChatMessageRules.valid(clientId, text))
      throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "消息格式无效");
    var snapshot = one(mapper.conversation(id));
    PairState pair = null;
    if (number(snapshot, "kind") == DIRECT_KIND) {
      long low = number(snapshot, "low_user_id"), high = number(snapshot, "high_user_id");
      if (user != low && user != high) throw missing();
      pair = relation.lockPair(user, user == low ? high : low);
      if (pair.blocked()) throw missing();
    }
    Map<String, Object> trip = null;
    if (number(snapshot, "kind") == GROUP_KIND)
      trip = one(mapper.lockTrip(number(snapshot, "trip_id")));
    var c = one(mapper.lockConversation(id));
    var membership = mapper.membership(id, user);
    if (((Number) c.get("kind")).intValue() == GROUP_KIND && membership.isEmpty()) throw missing();
    byte[] idb = clientId.getBytes(StandardCharsets.UTF_8);
    var retry = mapper.retry(id, user, idb);
    if (!retry.isEmpty()) {
      if (!IdempotencyRules.sameRequest(
          (byte[]) retry.getFirst().get("request_digest"), digest(text)))
        throw new ApiError(ApiStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", "客户端消息编号已用于其他内容");
      return message(retry.getFirst(), id);
    }
    if (trip != null
        && !GroupChatRules.canSend(
            mapper.members(id).size(),
            number(trip, "status") == TRIP_CANCELLED,
            clock.instant(),
            instant(trip.get("departure_end")).plus(java.time.Duration.ofDays(1))))
      throw new ApiError(ApiStatus.CONFLICT, "GROUP_READ_ONLY", "群聊当前只读");
    if (pair != null) relation.consume(pair, user);
    mapper.bump(id);
    long seq = number(one(mapper.lockConversation(id)), "last_seq");
    mapper.insertMessage(id, seq, user, idb, digest(text), text, Timestamp.from(clock.instant()));
    if (trip != null) mapper.hideBlockedRecipients(id, seq, user);
    return message(one(mapper.message(id, user, 1, seq)), id);
  }

  private String hiddenNickname(long viewer, Map<String, Object> member) {
    long target = number(member, "user_id");
    if (viewer != target) {
      try {
        relation.relationship(viewer, target);
      } catch (ApiError error) {
        if (error.status() == ApiStatus.NOT_FOUND) return null;
        throw error;
      }
    }
    return (String) member.get("nickname");
  }

  private static byte[] digest(String s) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private static Instant instant(Object value) {
    if (value instanceof Timestamp timestamp) return timestamp.toInstant();
    if (value instanceof LocalDateTime local) return local.toInstant(ZoneOffset.UTC);
    return Instant.parse(String.valueOf(value));
  }

  private static Map<String, Object> one(List<Map<String, Object>> x) {
    if (x.isEmpty()) throw missing();
    return x.getFirst();
  }

  private static long number(Map<String, Object> row, String key) {
    Object value = row.get(key);
    if (value == null) value = row.get(key.toUpperCase(java.util.Locale.ROOT));
    if (value instanceof Number number) return number.longValue();
    throw new ApiError(ApiStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "会话数据缺少 " + key);
  }

  private static ApiError missing() {
    return new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "会话不存在");
  }
}
