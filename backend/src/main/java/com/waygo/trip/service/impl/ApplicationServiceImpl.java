package com.waygo.trip.service.impl;

import com.waygo.events.dto.NotificationChanged;
import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import com.waygo.platform.security.SecurityContext;
import com.waygo.trip.dto.request.CreateApplicationRequest;
import com.waygo.trip.dto.response.ApplicationApplicant;
import com.waygo.trip.dto.response.ApplicationListResponse;
import com.waygo.trip.dto.response.ApplicationResponse;
import com.waygo.trip.dto.response.ApplicationTripSummary;
import com.waygo.trip.dto.response.ParticipationLeaveResponse;
import com.waygo.trip.mapper.ApplicationMapper;
import com.waygo.trip.service.ApplicationService;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class ApplicationServiceImpl implements ApplicationService {
  private static final int PAGE_SIZE = 20;
  private static final int STATUS_EXPIRED_TRIP = 3;
  private static final int MAX_NOTE_LENGTH = 300;
  private static final int HTTP_CREATED = 201;
  private static final int HTTP_OK = 200;
  private static final int STATUS_PENDING = 1;
  private static final int STATUS_ACCEPTED = 2;
  private static final int STATUS_REJECTED = 3;
  private static final int STATUS_WITHDRAWN = 4;
  private static final int STATUS_TERMINATED = 5;
  private static final int PARTICIPATION_MEMBER_KIND = 2;
  private static final int REASON_USER_WITHDRAWAL = 1;
  private static final int REASON_TIME_CONFLICT = 2;
  private static final int REASON_BLOCKED = 3;
  private static final int REASON_CANCELLED = 4;
  private static final int REASON_EXPIRED = 5;
  private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 128;
  private static final int MIN_PRINTABLE_ASCII = 33;
  private static final int MAX_PRINTABLE_ASCII = 126;
  private final ApplicationMapper mapper;
  private final ObjectMapper json;
  private final java.time.Clock clock;
  private final com.waygo.chat.service.TripChatLifecycleService chat;
  private final com.waygo.contact.service.TripContactLifecycleService contacts;
  private final ApplicationEventPublisher eventPublisher;

  public ApplicationServiceImpl(
      ApplicationMapper mapper,
      ObjectMapper json,
      com.waygo.chat.service.TripChatLifecycleService chat,
      com.waygo.contact.service.TripContactLifecycleService contacts,
      java.time.Clock clock,
      ApplicationEventPublisher eventPublisher) {
    this.mapper = mapper;
    this.json = json;
    this.clock = clock;
    this.chat = chat;
    this.contacts = contacts;
    this.eventPublisher = eventPublisher;
  }

  @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
  @Override
  public ApplicationResponse apply(
      String tripValue, CreateApplicationRequest body, HttpServletRequest request) {
    long userId = SecurityContext.userId();
    long tripId = id(tripValue);
    String note = body == null ? null : body.note();
    if (note != null && note.codePointCount(0, note.length()) > MAX_NOTE_LENGTH)
      throw bad("note", "申请说明最多 300 字");
    byte[] route = bytes("POST /trips/" + tripId + "/applications");
    byte[] key = idempotencyKey(request);
    byte[] digest = sha256(tripId + "\\n" + (note == null ? "" : note));
    long ownerId = number(one(mapper.tripSnapshot(tripId)), "owner_id");
    if (mapper.blocked(ownerId, userId))
      throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "行程不存在");
    Map<String, Object> replay = claim(userId, route, key, digest);
    if (replay != null) return responseFromSummary(replay);
    mapper.lockAccountChanges();
    if (mapper.inactive(userId, ownerId))
      throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "用户不可见");
    lockSchedules(userId, ownerId);
    if (mapper.blocked(ownerId, userId))
      throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "行程不存在");
    Map<String, Object> trip = one(mapper.trip(tripId));
    if (number(trip, "owner_id") != ownerId) throw state("行程发布者已变化");
    if (ownerId == userId) throw state("不能申请自己发布的行程");
    if (number(trip, "status") != 1 || number(trip, "departure_end") <= clock.millis())
      throw conflict("TRIP_EXPIRED", "行程已结束");
    if (booleanValue(trip, "paused")) throw state("该行程已暂停招募");
    if (!mapper.findCurrent(tripId, userId).isEmpty()) throw state("已有待审核申请");
    if (number(trip, "confirmed") >= number(trip, "capacity"))
      throw conflict("TRIP_FULL", "当前行程已满员");
    if (!mapper.findParticipation(tripId, userId).isEmpty()) throw state("你已加入该行程");
    if (!mapper.findRejection(tripId, userId).isEmpty()) throw state("该行程已拒绝过你的申请");
    int created = mapper.create(tripId, userId, note);
    if (created != 1) throw state("申请未能创建");
    long applicationId = mapper.lastInsertedId();
    mapper.pointCurrent(tripId, userId, applicationId);
    emit(ownerId, tripId, applicationId, "APPLICATION_SUBMITTED", "APPLICATION_NEW");
    Map<String, Object> row = application(applicationId);
    ApplicationResponse result = response(row);
    complete(userId, route, key, HTTP_CREATED, result);
    return result;
  }

  @Override
  public ApplicationListResponse listForTrip(String tripValue, HttpServletRequest request) {
    long userId = SecurityContext.userId();
    long tripId = id(tripValue);
    Map<String, Object> trip = one(mapper.tripSnapshot(tripId));
    if (number(trip, "owner_id") != userId) throw forbidden();
    int offset = offset(request);
    return page(
        mapper.listForTrip(tripId, status(request.getParameter("status")), offset, PAGE_SIZE + 1),
        offset);
  }

  @Override
  public ApplicationListResponse listMine(HttpServletRequest request) {
    int offset = offset(request);
    return page(
        mapper.listMine(
            SecurityContext.userId(),
            status(request.getParameter("status")),
            offset,
            PAGE_SIZE + 1),
        offset);
  }

  @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
  @Override
  public ApplicationResponse accept(String value, HttpServletRequest request) {
    return resolve(value, request, "accept", true);
  }

  @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
  @Override
  public ApplicationResponse reject(String value, HttpServletRequest request) {
    return resolve(value, request, "reject", false);
  }

  @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
  @Override
  public ApplicationResponse withdraw(String value, HttpServletRequest request) {
    return resolve(value, request, "withdraw", false);
  }

  @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
  @Override
  public ParticipationLeaveResponse leave(
      String value, boolean confirmed, HttpServletRequest request) {
    if (!confirmed) throw bad("confirmed", "请确认退出行程");
    long actor = SecurityContext.userId();
    long participationId = id(value);
    byte[] route = bytes("POST /participations/" + participationId + "/leave");
    byte[] key = idempotencyKey(request);
    byte[] digest = sha256(participationId + "\n" + confirmed);
    Map<String, Object> replay = claim(actor, route, key, digest);
    if (replay != null)
      return new ParticipationLeaveResponse(
          str(replay, "participationId"), str(replay, "tripId"), str(replay, "endReason"));
    Map<String, Object> row = one(mapper.participation(participationId));
    long userId = number(row, "userId");
    long tripId = number(row, "tripId");
    long ownerId = number(row, "ownerId");
    if (actor != userId || number(row, "kind") != PARTICIPATION_MEMBER_KIND) throw forbidden();
    lockSchedules(actor, ownerId);
    row = one(mapper.participation(participationId));
    if (row.get("endedAt") != null) throw state("参与状态已变化");
    if (number(row, "departureEnd") <= clock.millis()) throw conflict("TRIP_EXPIRED", "行程已结束");
    if (mapper.endParticipation(participationId, 1) != 1) throw state("参与状态已变化");
    mapper.releaseSeatByTrip(tripId);
    mapper.removeCurrentParticipation(participationId);
    chat.revokeParticipation(participationId);
    contacts.invalidateParticipation(participationId);
    mapper.createLifecycleEvent("MEMBER_LEFT", participationId);
    long eventId = mapper.lastInsertedId();
    notify(ownerId, tripId, null, eventId, "MEMBER_LEFT");
    notify(userId, tripId, null, eventId, "MEMBER_LEFT");
    ParticipationLeaveResponse result =
        new ParticipationLeaveResponse(
            Long.toString(participationId), Long.toString(tripId), "LEFT");
    completeLeave(actor, route, key, result);
    return result;
  }

  private void completeLeave(
      long userId, byte[] route, byte[] key, ParticipationLeaveResponse result) {
    try {
      mapper.completeIdempotency(
          userId,
          route,
          key,
          HTTP_OK,
          json.writeValueAsString(
              Map.of(
                  "participationId", result.participationId(),
                  "tripId", result.tripId(),
                  "endReason", result.endReason())));
    } catch (Exception exception) {
      throw state("无法保存幂等结果");
    }
  }

  private ApplicationResponse resolve(
      String value, HttpServletRequest request, String action, boolean accept) {
    long actor = SecurityContext.userId();
    long applicationId = id(value);
    Map<String, Object> before = one(mapper.applicationSnapshot(applicationId));
    long tripId = number(before, "trip_id");
    long applicant = number(before, "user_id");
    long owner = number(before, "ownerId");
    if (action.equals("withdraw") ? actor != applicant : actor != owner) throw forbidden();
    byte[] route = bytes("POST /applications/" + applicationId + "/" + action);
    byte[] key = idempotencyKey(request);
    byte[] digest = sha256(action + "\\n" + applicationId);
    mapper.lockAccountChanges();
    if (accept && mapper.inactive(owner, applicant))
      throw new ApiError(ApiStatus.CONFLICT, "STATE_CHANGED", "申请当前不可操作");
    lockSchedules(actor, applicant);
    Map<String, Object> trip = one(mapper.trip(tripId));
    Map<String, Object> current = application(applicationId);
    if (accept && mapper.blocked(owner, applicant))
      throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "申请当前不可操作");
    if (accept
        && (number(trip, "status") == STATUS_EXPIRED_TRIP
            || number(trip, "departure_end") <= clock.millis()))
      throw conflict("TRIP_EXPIRED", "行程已结束");
    if (number(current, "status") != 1 || mapper.findCurrent(tripId, applicant).isEmpty())
      throw state("申请状态已变化");
    String groupConversationId = null;
    if (accept) {
      if (number(trip, "status") != 1 || number(trip, "departure_end") <= clock.millis())
        throw conflict("TRIP_EXPIRED", "行程已结束");
      if (number(trip, "confirmed") >= number(trip, "capacity"))
        throw conflict("TRIP_FULL", "当前行程已满员");
      if (mapper.reserveSeat(tripId) != 1) throw conflict("TRIP_FULL", "当前行程已满员");
      List<Map<String, Object>> conflicts = mapper.conflicts(applicant, tripId);
      long start = number(trip, "departure_start");
      long end = number(trip, "departure_end");
      if (conflicts.stream()
          .anyMatch(
              row -> number(row, "departureStart") <= end && number(row, "departureEnd") >= start))
        throw conflict("TIME_CONFLICT", "申请者已有时间冲突的同行申请");
      if (mapper.change(applicationId, STATUS_ACCEPTED, null) != 1) throw state("申请状态已变化");
      mapper.removeCurrent(applicationId);
      mapper.createParticipation(tripId, applicant, applicationId);
      long participationId = mapper.lastInsertedId();
      mapper.pointParticipation(tripId, applicant, participationId);
      groupConversationId = chat.synchronizeMembers(tripId).groupConversationId();
      notifyMembersJoined(tripId, applicationId, participationId);
      emit(applicant, tripId, applicationId, "APPLICATION_ACCEPTED", "APPLICATION_ACCEPTED");
      for (Map<String, Object> pending : mapper.conflictingApplications(applicant, tripId)) {
        long id = number(pending, "applicationId");
        long otherTrip = number(pending, "tripId");
        long otherApplicant = number(pending, "userId");
        if (mapper.change(id, STATUS_WITHDRAWN, REASON_TIME_CONFLICT) == 1) {
          mapper.removeCurrent(id);
          emit(otherApplicant, otherTrip, id, "APPLICATION_TIME_CONFLICT", "APPLICATION_WITHDRAWN");
        }
      }
    } else {
      int status = action.equals("reject") ? STATUS_REJECTED : STATUS_WITHDRAWN;
      if (mapper.change(
              applicationId, status, action.equals("withdraw") ? REASON_USER_WITHDRAWAL : null)
          != 1) throw state("申请状态已变化");
      mapper.removeCurrent(applicationId);
      if (action.equals("reject")) mapper.rejectFlag(tripId, applicant, applicationId);
      emit(
          action.equals("reject") ? applicant : owner,
          tripId,
          applicationId,
          action.equals("reject") ? "APPLICATION_REJECTED" : "APPLICATION_WITHDRAWN",
          action.equals("reject") ? "APPLICATION_REJECTED" : "APPLICATION_WITHDRAWN");
    }
    ApplicationResponse result = response(application(applicationId));
    if (accept)
      result =
          new ApplicationResponse(
              result.applicationId(),
              result.tripId(),
              result.userId(),
              result.status(),
              result.closeReason(),
              result.note(),
              result.participationId(),
              groupConversationId,
              result.endReason(),
              result.tripSummary(),
              result.createdAt(),
              result.applicant());
    complete(actor, route, key, HTTP_OK, result);
    return result;
  }

  private void emit(
      long recipient, long tripId, long applicationId, String eventType, String notificationKind) {
    mapper.createEvent(eventType, applicationId);
    notify(recipient, tripId, applicationId, mapper.lastInsertedId(), notificationKind);
  }

  private void notifyMembersJoined(long tripId, long applicationId, long participationId) {
    mapper.createEvent("MEMBER_JOINED", participationId);
    long eventId = mapper.lastInsertedId();
    for (Map<String, Object> member : mapper.currentMembers(tripId))
      notify(number(member, "userId"), tripId, applicationId, eventId, "MEMBER_JOINED");
  }

  private void notify(
      long recipient, long tripId, Long applicationId, long eventId, String notificationKind) {
    mapper.notify(recipient, tripId, applicationId, eventId, notificationKind);
    eventPublisher.publishEvent(new NotificationChanged(List.of(recipient)));
  }

  private void lockSchedules(long firstId, long secondId) {
    long first = Math.min(firstId, secondId);
    long second = Math.max(firstId, secondId);
    mapper.lockSchedule(first);
    if (second != first) mapper.lockSchedule(second);
  }

  private Map<String, Object> claim(long user, byte[] route, byte[] key, byte[] digest) {
    List<Map<String, Object>> previous = mapper.findIdempotency(user, route, key);
    if (!previous.isEmpty()) {
      return replay(previous.get(0), digest);
    }
    mapper.deleteExpiredIdempotency(user, route, key);
    mapper.insertIdempotency(user, route, key, digest);
    List<Map<String, Object>> registered = mapper.findIdempotency(user, route, key);
    return registered.isEmpty() || registered.get(0).get("httpStatus") == null
        ? null
        : replay(registered.get(0), digest);
  }

  private Map<String, Object> replay(Map<String, Object> row, byte[] digest) {
    if (!MessageDigest.isEqual((byte[]) row.get("digest"), digest))
      throw conflict("IDEMPOTENCY_CONFLICT", "幂等键已用于不同请求");
    String summary = String.valueOf(row.get("summary"));
    try {
      return json.readValue(summary, Map.class);
    } catch (Exception exception) {
      throw state("幂等结果不可用");
    }
  }

  private void complete(
      long user, byte[] route, byte[] key, int status, ApplicationResponse result) {
    try {
      Map<String, Object> safeResult = new java.util.LinkedHashMap<>();
      safeResult.put("applicationId", result.applicationId());
      safeResult.put("tripId", result.tripId());
      safeResult.put("userId", result.userId());
      safeResult.put("status", result.status());
      safeResult.put("closeReason", result.closeReason());
      safeResult.put("note", result.note());
      safeResult.put("participationId", result.participationId());
      safeResult.put("endReason", result.endReason());
      mapper.completeIdempotency(user, route, key, status, json.writeValueAsString(safeResult));
    } catch (Exception exception) {
      throw state("无法保存幂等结果");
    }
  }

  private ApplicationResponse responseFromSummary(Map<String, Object> row) {
    return new ApplicationResponse(
        str(row, "applicationId"),
        str(row, "tripId"),
        str(row, "userId"),
        str(row, "status"),
        str(row, "closeReason"),
        str(row, "note"),
        str(row, "participationId"),
        str(row, "groupConversationId"),
        str(row, "endReason"),
        tripSummary(row),
        str(row, "createdAt"),
        applicant(row));
  }

  private ApplicationResponse response(Map<String, Object> row) {
    Object statusValue = row.get("status");
    String status =
        statusValue instanceof Number
            ? switch (((Number) statusValue).intValue()) {
              case 1 -> "PENDING";
              case STATUS_ACCEPTED -> "ACCEPTED";
              case STATUS_REJECTED -> "REJECTED";
              case STATUS_WITHDRAWN -> "WITHDRAWN";
              default -> "TERMINATED";
            }
            : String.valueOf(statusValue);
    return new ApplicationResponse(
        first(row, "applicationId", "id"),
        first(row, "tripId", "trip_id"),
        first(row, "userId", "user_id"),
        status,
        reason(row.get("closeReason")),
        str(row, "note"),
        str(row, "participationId"),
        str(row, "groupConversationId"),
        str(row, "endReason"),
        tripSummary(row),
        str(row, "createdAt"),
        applicant(row));
  }

  private static String first(Map<String, Object> row, String one, String two) {
    String value = str(row, one);
    return value == null ? str(row, two) : value;
  }

  private static String reason(Object value) {
    if (value == null || value instanceof String) return (String) value;
    return switch (Integer.parseInt(String.valueOf(value))) {
      case REASON_USER_WITHDRAWAL -> "USER_WITHDRAWAL";
      case REASON_TIME_CONFLICT -> "TIME_CONFLICT";
      case REASON_BLOCKED -> "BLOCKED";
      case REASON_CANCELLED -> "CANCELLED";
      default -> "EXPIRED";
    };
  }

  private static ApplicationTripSummary tripSummary(Map<String, Object> row) {
    Object existing = row.get("tripSummary");
    if (existing instanceof Map<?, ?> summary) {
      return new ApplicationTripSummary(
          String.valueOf(summary.get("originText")),
          String.valueOf(summary.get("destinationText")),
          String.valueOf(summary.get("departureStart")),
          summary.get("status") == null ? null : String.valueOf(summary.get("status")));
    }
    String origin = str(row, "originText");
    if (origin == null) return null;
    return new ApplicationTripSummary(
        origin, str(row, "destinationText"), str(row, "departureStart"), str(row, "tripStatus"));
  }

  private static ApplicationApplicant applicant(Map<String, Object> row) {
    String userId = first(row, "userId", "user_id");
    String nickname = str(row, "nickname");
    return userId == null || nickname == null ? null : new ApplicationApplicant(userId, nickname);
  }

  private ApplicationListResponse page(List<Map<String, Object>> rows, int offset) {
    boolean more = rows.size() > PAGE_SIZE;
    List<ApplicationResponse> items = rows.stream().limit(PAGE_SIZE).map(this::response).toList();
    String next =
        more
            ? Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(
                    Integer.toString(offset + PAGE_SIZE).getBytes(StandardCharsets.UTF_8))
            : null;
    return new ApplicationListResponse(items, next);
  }

  private static Integer status(String value) {
    if (value == null || value.isBlank()) return null;
    return switch (value) {
      case "PENDING" -> STATUS_PENDING;
      case "ACCEPTED" -> STATUS_ACCEPTED;
      case "REJECTED" -> STATUS_REJECTED;
      case "WITHDRAWN" -> STATUS_WITHDRAWN;
      case "TERMINATED" -> STATUS_TERMINATED;
      default -> throw bad("status", "申请状态无效");
    };
  }

  private static int offset(HttpServletRequest request) {
    String cursor = request.getParameter("cursor");
    if (cursor == null) return 0;
    try {
      int value =
          Integer.parseInt(
              new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8));
      if (value < 0) throw new NumberFormatException();
      return value;
    } catch (RuntimeException exception) {
      throw bad("cursor", "分页游标无效");
    }
  }

  private static long id(String value) {
    try {
      long result = Long.parseLong(value);
      if (result < 1) throw new NumberFormatException();
      return result;
    } catch (RuntimeException exception) {
      throw bad("id", "编号无效");
    }
  }

  private static boolean booleanValue(Map<String, Object> row, String key) {
    Object value = row.get(key);
    if (value instanceof Boolean flag) return flag;
    if (value instanceof Number number) return number.longValue() != 0;
    return "true".equalsIgnoreCase(String.valueOf(value)) || "1".equals(String.valueOf(value));
  }

  private static long number(Map<String, Object> row, String key) {
    Object value = row.get(key);
    if (value instanceof Number number) return number.longValue();
    if (value instanceof Timestamp time) return time.getTime();
    if (value instanceof java.util.Date date) return date.getTime();
    if (value == null) throw new IllegalArgumentException("Missing numeric value: " + key);
    String text = String.valueOf(value);
    try {
      return Long.parseLong(text);
    } catch (NumberFormatException ignored) {
      try {
        return OffsetDateTime.parse(text).toInstant().toEpochMilli();
      } catch (RuntimeException ignoredOffset) {
        return LocalDateTime.parse(text).toInstant(ZoneOffset.UTC).toEpochMilli();
      }
    }
  }

  private static String str(Map<String, Object> row, String key) {
    Object value = row.get(key);
    if (value instanceof java.util.Date date)
      return Instant.ofEpochMilli(date.getTime()).toString();
    return value == null ? null : String.valueOf(value);
  }

  private static Map<String, Object> one(List<Map<String, Object>> rows) {
    if (rows.isEmpty()) throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "资源不存在");
    return rows.get(0);
  }

  private Map<String, Object> application(long id) {
    return one(mapper.application(id));
  }

  private static byte[] idempotencyKey(HttpServletRequest request) {
    String value = request.getHeader("Idempotency-Key");
    if (value == null
        || value.isBlank()
        || value.length() > MAX_IDEMPOTENCY_KEY_LENGTH
        || !value.chars().allMatch(c -> c >= MIN_PRINTABLE_ASCII && c <= MAX_PRINTABLE_ASCII))
      throw bad("Idempotency-Key", "请提供有效幂等键");
    return bytes(value);
  }

  private static byte[] bytes(String value) {
    return value.getBytes(StandardCharsets.US_ASCII);
  }

  private static byte[] sha256(String value) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException(exception);
    }
  }

  private static ApiError bad(String field, String message) {
    return new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
  }

  private static ApiError state(String message) {
    return new ApiError(ApiStatus.CONFLICT, "STATE_CHANGED", message);
  }

  private static ApiError conflict(String code, String message) {
    return new ApiError(ApiStatus.CONFLICT, code, message);
  }

  private static ApiError forbidden() {
    return new ApiError(ApiStatus.FORBIDDEN, "FORBIDDEN", "无权操作该申请");
  }
}
