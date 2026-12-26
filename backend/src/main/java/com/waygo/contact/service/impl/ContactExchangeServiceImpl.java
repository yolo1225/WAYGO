package com.waygo.contact.service.impl;

import com.waygo.contact.dto.ContactCardCreatedResponse;
import com.waygo.contact.dto.ContactCardRequest;
import com.waygo.contact.dto.ContactCardResponse;
import com.waygo.contact.dto.ContactRequestPage;
import com.waygo.contact.dto.ContactRequestResponse;
import com.waygo.contact.mapper.ContactExchangeMapper;
import com.waygo.contact.service.ContactExchangeService;
import com.waygo.events.service.NotificationEventService;
import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import com.waygo.relation.dto.PairState;
import com.waygo.relation.service.RelationService;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ContactExchangeServiceImpl implements ContactExchangeService {
  private static final int PENDING = 1;
  private static final int ACCEPTED = 2;
  private static final int REJECTED = 3;
  private static final int COMPLETED = 4;
  private static final int CLOSED = 5;
  private static final int INVALID = 6;
  private static final int UNDECIDED = 0;
  private static final int SHARED = 1;
  private static final int SKIPPED = 2;
  private static final int WECHAT = 1;
  private static final int PHONE = 2;
  private static final int MAX_PAGE_SIZE = 100;
  private static final int GCM_NONCE_BYTES = 12;
  private static final int GCM_TAG_BITS = 128;
  private static final int MAX_CONTACT_LENGTH = 64;
  private static final int AES_256_KEY_BYTES = 32;
  private final ContactExchangeMapper mapper;
  private final RelationService relation;
  private final NotificationEventService notifications;
  private final byte[] encryptionKey;
  private final String keyVersion;
  private final Clock clock;
  private final SecureRandom secureRandom = new SecureRandom();

  public ContactExchangeServiceImpl(
      ContactExchangeMapper mapper,
      RelationService relation,
      NotificationEventService notifications,
      @Value("${waygo.contact-encryption-key:}") String encryptionKey,
      @Value("${waygo.contact-key-version:v1}") String keyVersion,
      Clock clock) {
    this.mapper = mapper;
    this.relation = relation;
    this.notifications = notifications;
    this.encryptionKey = decodeKey(encryptionKey);
    this.keyVersion = keyVersion;
    this.clock = clock;
  }

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public ContactRequestResponse create(long userId, String tripText, String recipientText) {
    mapper.lockAccountChanges();
    long tripId = parseId(tripText);
    long recipientId = parseId(recipientText);
    if (userId == recipientId) throw validation("recipientId", "不能向自己发起交换请求");
    Map<String, Object> trip = first(mapper.lockTrip(tripId));
    if (trip == null) throw missing();
    if (number(trip, "status") != 1 || !future(trip.get("departure_end")))
      throw new ApiError(ApiStatus.CONFLICT, "TRIP_EXPIRED", "行程已结束");
    Map<String, Object> sender = first(mapper.currentParticipant(tripId, userId));
    Map<String, Object> recipient = first(mapper.currentParticipant(tripId, recipientId));
    if (sender == null || recipient == null) throw missing();
    PairState pair = relation.lockPair(userId, recipientId);
    if (pair.blocked()) throw missing();
    if (first(mapper.activeRequest(tripId, pair.pairId())) != null) stateChanged("双方已有进行中的联系方式交换");
    mapper.insertRequest(
        tripId, pair.pairId(), userId, recipientId, number(sender, "id"), number(recipient, "id"));
    long requestId = mapper.lastInsertedId();
    notifications.notifyContact(recipientId, tripId, requestId, null, "CONTACT_REQUEST_CREATED");
    return getResponse(requestId);
  }

  @Override
  public ContactRequestPage list(
      long userId, String direction, String statusText, String tripText, int limit, String cursor) {
    if (direction != null && !List.of("SENT", "RECEIVED").contains(direction))
      throw validation("direction", "direction 无效");
    if (limit < 1 || limit > MAX_PAGE_SIZE) throw validation("limit", "limit 必须介于 1 和 100 之间");
    Integer status = statusText == null ? null : statusCode(statusText);
    Long tripId = tripText == null ? null : parseId(tripText);
    Long beforeId =
        cursor == null || cursor.isBlank()
            ? null
            : parseCursor(cursor, userId, direction, statusText, tripText, limit);
    List<Map<String, Object>> rows =
        mapper.listRequests(userId, direction, status, tripId, beforeId, limit + 1);
    boolean more = rows.size() > limit;
    if (more) rows = rows.subList(0, limit);
    List<ContactRequestResponse> items =
        rows.stream().map(row -> response(row, mapper.cards(number(row, "id")))).toList();
    String next =
        more && !rows.isEmpty()
            ? encodeCursor(
                number(rows.getLast(), "id"), userId, direction, statusText, tripText, limit)
            : null;
    return new ContactRequestPage(items, next);
  }

  @Override
  @Transactional
  public ContactRequestResponse accept(long userId, String requestText) {
    mapper.lockAccountChanges();
    Map<String, Object> request = lockRequest(requestText, userId);
    if (number(request, "status") != PENDING) stateChanged("请求状态已变化");
    ensureCurrent(request);
    mapper.decide(number(request, "id"), userId, UNDECIDED, ACCEPTED);
    notifications.notifyContact(
        number(request, "requester_id"),
        number(request, "trip_id"),
        number(request, "id"),
        null,
        "CONTACT_REQUEST_ACCEPTED");
    return getResponse(number(request, "id"));
  }

  @Override
  @Transactional
  public ContactRequestResponse reject(long userId, String requestText) {
    mapper.lockAccountChanges();
    Map<String, Object> request = lockRequest(requestText, userId);
    if (number(request, "status") != PENDING) stateChanged("请求状态已变化");
    ensureCurrent(request);
    mapper.decide(number(request, "id"), userId, UNDECIDED, REJECTED);
    notifications.notifyContact(
        number(request, "requester_id"),
        number(request, "trip_id"),
        number(request, "id"),
        null,
        "CONTACT_REQUEST_REJECTED");
    return getResponse(number(request, "id"));
  }

  @Override
  @Transactional
  public ContactRequestResponse skip(long userId, String requestText) {
    mapper.lockAccountChanges();
    Map<String, Object> request = lockRequest(requestText, userId);
    requireAccepted(request);
    int existing = decision(request, userId);
    if (existing == SKIPPED) return getResponse(number(request, "id"));
    if (existing != UNDECIDED) stateChanged("已分享联系方式，不能改为不分享");
    ensureCurrent(request);
    mapper.decide(number(request, "id"), userId, SKIPPED, 0);
    long other = otherUser(request, userId);
    notifications.notifyContact(
        other, number(request, "trip_id"), number(request, "id"), null, "CONTACT_CARD_SKIPPED");
    finishIfDecided(request, userId, SKIPPED);
    return getResponse(number(request, "id"));
  }

  @Override
  @Transactional
  public ContactRequestResponse close(long userId, String requestText) {
    mapper.lockAccountChanges();
    Map<String, Object> request = lockRequest(requestText, userId);
    if (!participant(request, userId)) throw missing();
    if (number(request, "status") == CLOSED) return getResponse(number(request, "id"));
    if (number(request, "status") != ACCEPTED) stateChanged("请求状态已变化");
    ensureCurrent(request);
    mapper.close(number(request, "id"));
    notifications.notifyContact(
        otherUser(request, userId),
        number(request, "trip_id"),
        number(request, "id"),
        null,
        "CONTACT_REQUEST_CLOSED");
    return getResponse(number(request, "id"));
  }

  @Override
  @Transactional
  public ContactCardCreatedResponse share(
      long userId, String requestText, ContactCardRequest body) {
    mapper.lockAccountChanges();
    long requestId = parseId(requestText);
    Map<String, Object> request = requireRequest(requestId, userId);
    requireAccepted(request);
    if (body == null
        || !body.confirmed()
        || body.value() == null
        || body.value().isBlank()
        || body.value().codePointCount(0, body.value().length()) > MAX_CONTACT_LENGTH)
      throw validation("value", "请确认并填写 1 至 64 字的联系方式");
    int kind =
        switch (body.kind() == null ? "" : body.kind()) {
          case "WECHAT" -> WECHAT;
          case "PHONE" -> PHONE;
          default -> throw validation("kind", "联系方式类型无效");
        };
    if (decision(request, userId) != UNDECIDED) stateChanged("本次交换已作出决定");
    ensureCurrent(request);
    long recipientId = otherUser(request, userId);
    mapper.insertCard(requestId, userId, recipientId, kind);
    long cardId = mapper.lastInsertedId();
    EncryptedValue encrypted = encrypt(cardId, userId, recipientId, kind, body.value());
    mapper.insertSecret(cardId, keyVersion, encrypted.nonce(), encrypted.ciphertext());
    mapper.decide(requestId, userId, SHARED, 0);
    notifications.notifyContact(
        recipientId, number(request, "trip_id"), requestId, cardId, "CONTACT_CARD_SHARED");
    finishIfDecided(request, userId, SHARED);
    return new ContactCardCreatedResponse(
        Long.toString(cardId), Long.toString(userId), Long.toString(recipientId), body.kind());
  }

  @Override
  public ContactCardResponse readCard(long userId, String cardText) {
    long cardId = parseId(cardText);
    Map<String, Object> card = first(mapper.cardForRead(cardId, userId));
    if (card == null
        || number(card, "blocked") == 1
        || card.get("invalidated_at") != null
        || number(card, "trip_status") != 1
        || !future(card.get("departure_end"))
        || !List.of(ACCEPTED, COMPLETED, CLOSED).contains(intNumber(card, "request_status"))
        || card.get("ciphertext") == null) throw missing();
    String value =
        decrypt(
            cardId,
            number(card, "sender_id"),
            number(card, "recipient_id"),
            intNumber(card, "kind"),
            String.valueOf(card.get("key_version")),
            (byte[]) card.get("nonce"),
            (byte[]) card.get("ciphertext"));
    return new ContactCardResponse(
        Long.toString(cardId), number(card, "kind") == WECHAT ? "WECHAT" : "PHONE", value);
  }

  @Override
  @Transactional
  public void withdraw(long userId, String cardText) {
    mapper.lockAccountChanges();
    long cardId = parseId(cardText);
    Map<String, Object> snapshot = first(mapper.cardSnapshot(cardId));
    if (snapshot == null || number(snapshot, "sender_id") != userId) throw missing();
    requireRequest(number(snapshot, "request_id"), userId);
    Map<String, Object> card = first(mapper.lockCard(cardId));
    if (card == null || number(card, "sender_id") != userId) throw missing();
    if (card.get("invalidated_at") != null) return;
    mapper.invalidateCard(cardId, 1);
    mapper.deleteSecret(cardId);
    long requestId = number(card, "request_id");
    Map<String, Object> request = first(mapper.lockRequest(requestId));
    notifications.notifyContact(
        number(card, "recipient_id"),
        number(request, "trip_id"),
        requestId,
        cardId,
        "CONTACT_CARD_WITHDRAWN");
  }

  private void finishIfDecided(Map<String, Object> request, long userId, int newDecision) {
    int requester = intNumber(request, "requester_card_decision");
    int recipient = intNumber(request, "recipient_card_decision");
    if (number(request, "requester_id") == userId) requester = newDecision;
    else recipient = newDecision;
    if (requester == UNDECIDED || recipient == UNDECIDED) return;
    long id = number(request, "id"), tripId = number(request, "trip_id");
    notifications.notifyContact(
        number(request, "requester_id"), tripId, id, null, "CONTACT_REQUEST_COMPLETED");
    notifications.notifyContact(
        number(request, "recipient_id"), tripId, id, null, "CONTACT_REQUEST_COMPLETED");
  }

  private ContactRequestResponse getResponse(long requestId) {
    Map<String, Object> row = first(mapper.lockRequest(requestId));
    return response(row, mapper.cards(requestId));
  }

  private ContactRequestResponse response(
      Map<String, Object> row, List<Map<String, Object>> cards) {
    List<ContactRequestResponse.ContactCardSummary> summaries = new ArrayList<>();
    for (Map<String, Object> card : cards)
      summaries.add(
          new ContactRequestResponse.ContactCardSummary(
              Long.toString(number(card, "id")),
              Long.toString(number(card, "sender_id")),
              card.get("invalidated_at") == null));
    return new ContactRequestResponse(
        Long.toString(number(row, "id")),
        Long.toString(number(row, "trip_id")),
        Long.toString(number(row, "requester_id")),
        Long.toString(number(row, "recipient_id")),
        status(intNumber(row, "status")),
        decisionName(intNumber(row, "requester_card_decision")),
        decisionName(intNumber(row, "recipient_card_decision")),
        summaries);
  }

  private Map<String, Object> lockRequest(String requestText, long userId) {
    return requireRequest(parseId(requestText), userId);
  }

  private Map<String, Object> requireRequest(long requestId, long userId) {
    Map<String, Object> snapshot = first(mapper.requestSnapshot(requestId));
    if (snapshot == null || !participant(snapshot, userId)) throw missing();
    mapper.lockTrip(number(snapshot, "trip_id"));
    relation.lockPair(number(snapshot, "requester_id"), number(snapshot, "recipient_id"));
    Map<String, Object> row = first(mapper.lockRequest(requestId));
    if (row == null || !participant(row, userId)) throw missing();
    return row;
  }

  private void ensureCurrent(Map<String, Object> request) {
    if (number(request, "blocked") == 1) throw missing();
    if (number(request, "trip_status") != 1 || !future(request.get("departure_end")))
      throw new ApiError(ApiStatus.CONFLICT, "TRIP_EXPIRED", "行程已结束");
    if (first(
                mapper.currentParticipant(
                    number(request, "trip_id"), number(request, "requester_id")))
            == null
        || first(
                mapper.currentParticipant(
                    number(request, "trip_id"), number(request, "recipient_id")))
            == null) throw missing();
  }

  private static void requireAccepted(Map<String, Object> request) {
    if (number(request, "status") != ACCEPTED) stateChanged("请求尚未同意或已结束");
  }

  private static int decision(Map<String, Object> request, long userId) {
    if (number(request, "requester_id") == userId)
      return intNumber(request, "requester_card_decision");
    if (number(request, "recipient_id") == userId)
      return intNumber(request, "recipient_card_decision");
    throw missing();
  }

  private static int intNumber(Map<String, Object> row, String key) {
    return Math.toIntExact(number(row, key));
  }

  private static boolean participant(Map<String, Object> request, long userId) {
    return number(request, "requester_id") == userId || number(request, "recipient_id") == userId;
  }

  private static long otherUser(Map<String, Object> request, long userId) {
    if (number(request, "requester_id") == userId) return number(request, "recipient_id");
    if (number(request, "recipient_id") == userId) return number(request, "requester_id");
    throw missing();
  }

  private static String status(int value) {
    return switch (value) {
      case PENDING -> "PENDING";
      case ACCEPTED -> "ACCEPTED";
      case REJECTED -> "REJECTED";
      case COMPLETED -> "COMPLETED";
      case CLOSED -> "CLOSED";
      case INVALID -> "INVALID";
      default -> "INVALID";
    };
  }

  private static String decisionName(int value) {
    return switch (value) {
      case SHARED -> "SHARED";
      case SKIPPED -> "SKIPPED";
      default -> "UNDECIDED";
    };
  }

  private static int statusCode(String value) {
    return switch (value) {
      case "PENDING" -> PENDING;
      case "ACCEPTED" -> ACCEPTED;
      case "REJECTED" -> REJECTED;
      case "COMPLETED" -> COMPLETED;
      case "CLOSED" -> CLOSED;
      case "INVALID" -> INVALID;
      default -> throw validation("status", "status 无效");
    };
  }

  private boolean future(Object raw) {
    if (raw instanceof java.sql.Timestamp timestamp)
      return timestamp.toInstant().isAfter(clock.instant());
    if (raw instanceof java.time.LocalDateTime dateTime)
      return dateTime.isAfter(
          java.time.LocalDateTime.ofInstant(clock.instant(), java.time.ZoneOffset.UTC));
    return false;
  }

  private EncryptedValue encrypt(
      long cardId, long senderId, long recipientId, int kind, String value) {
    if (encryptionKey == null)
      throw new ApiError(
          ApiStatus.INTERNAL_SERVER_ERROR, "CONTACT_ENCRYPTION_UNAVAILABLE", "联系方式加密服务未配置");
    byte[] nonce = new byte[GCM_NONCE_BYTES];
    secureRandom.nextBytes(nonce);
    try {
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(
          Cipher.ENCRYPT_MODE,
          new SecretKeySpec(encryptionKey, "AES"),
          new GCMParameterSpec(GCM_TAG_BITS, nonce));
      cipher.updateAAD(aad(cardId, senderId, recipientId, kind));
      return new EncryptedValue(nonce, cipher.doFinal(value.getBytes(StandardCharsets.UTF_8)));
    } catch (GeneralSecurityException exception) {
      throw new ApiError(ApiStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "联系方式加密失败");
    }
  }

  private String decrypt(
      long cardId,
      long senderId,
      long recipientId,
      int kind,
      String storedVersion,
      byte[] nonce,
      byte[] ciphertext) {
    if (encryptionKey == null || !keyVersion.equals(storedVersion))
      throw new ApiError(
          ApiStatus.INTERNAL_SERVER_ERROR, "CONTACT_ENCRYPTION_UNAVAILABLE", "联系方式解密密钥不可用");
    try {
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(
          Cipher.DECRYPT_MODE,
          new SecretKeySpec(encryptionKey, "AES"),
          new GCMParameterSpec(GCM_TAG_BITS, nonce));
      cipher.updateAAD(aad(cardId, senderId, recipientId, kind));
      return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
    } catch (GeneralSecurityException exception) {
      throw new ApiError(ApiStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "联系方式解密失败");
    }
  }

  private static byte[] aad(long cardId, long senderId, long recipientId, int kind) {
    return (cardId + ":" + senderId + ":" + recipientId + ":" + kind)
        .getBytes(StandardCharsets.US_ASCII);
  }

  private static byte[] decodeKey(String encoded) {
    if (encoded == null || encoded.isBlank()) return null;
    try {
      byte[] key = Base64.getDecoder().decode(encoded);
      if (key.length != AES_256_KEY_BYTES) throw new IllegalArgumentException();
      return key;
    } catch (IllegalArgumentException exception) {
      throw new IllegalStateException(
          "WAYGO_CONTACT_ENCRYPTION_KEY must be base64-encoded 32 bytes");
    }
  }

  private static long parseId(String value) {
    try {
      long id = Long.parseLong(value);
      if (id < 1) throw new NumberFormatException();
      return id;
    } catch (RuntimeException exception) {
      throw missing();
    }
  }

  private static String encodeCursor(
      long beforeId, long userId, String direction, String status, String trip, int limit) {
    String binding = userId + ":" + direction + ":" + status + ":" + trip + ":" + limit;
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString((binding + ":" + beforeId).getBytes(StandardCharsets.UTF_8));
  }

  private static Long parseCursor(
      String cursor, long userId, String direction, String status, String trip, int limit) {
    try {
      String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
      String binding = userId + ":" + direction + ":" + status + ":" + trip + ":" + limit + ":";
      if (!decoded.startsWith(binding)) throw new IllegalArgumentException();
      long id = Long.parseLong(decoded.substring(binding.length()));
      if (id < 1) throw new IllegalArgumentException();
      return id;
    } catch (RuntimeException exception) {
      throw validation("cursor", "分页游标无效");
    }
  }

  private static long number(Map<String, Object> row, String key) {
    return ((Number) row.get(key)).longValue();
  }

  private static Map<String, Object> first(List<Map<String, Object>> rows) {
    return rows.isEmpty() ? null : rows.getFirst();
  }

  private static ApiError validation(String field, String message) {
    return new ApiError(
        ApiStatus.BAD_REQUEST,
        "VALIDATION_FAILED",
        message,
        List.of(Map.of("field", field, "message", message)));
  }

  private static void stateChanged(String message) {
    throw new ApiError(ApiStatus.CONFLICT, "STATE_CHANGED", message);
  }

  private static ApiError missing() {
    return new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "资源不存在");
  }

  private record EncryptedValue(byte[] nonce, byte[] ciphertext) {}
}
