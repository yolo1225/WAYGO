package com.waygo.trip.service.impl;

import com.waygo.chat.service.TripChatLifecycleService;
import com.waygo.contact.service.TripContactLifecycleService;
import com.waygo.events.service.NotificationEventService;
import com.waygo.identity.dto.response.PublicProfileResponse;
import com.waygo.identity.service.AuthService;
import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import com.waygo.platform.security.SecurityContext;
import com.waygo.trip.dto.response.MyTripResponse;
import com.waygo.trip.dto.response.MyTripsResponse;
import com.waygo.trip.dto.response.TripDetailResponse;
import com.waygo.trip.dto.response.TripDraftListResponse;
import com.waygo.trip.dto.response.TripDraftResponse;
import com.waygo.trip.dto.response.TripListResponse;
import com.waygo.trip.dto.response.TripMemberListResponse;
import com.waygo.trip.dto.response.TripMutationResponse;
import com.waygo.trip.dto.response.TripSummaryResponse;
import com.waygo.trip.mapper.TripMapper;
import com.waygo.trip.service.TripService;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

@Service
public class TripServiceImpl implements TripService {
  @Override
  public Map<String, Object> notifications(long userId, HttpServletRequest request) {
    String unreadValue = request.getParameter("unreadOnly");
    boolean unreadOnly;
    if (unreadValue == null || unreadValue.isBlank()) unreadOnly = false;
    else if (unreadValue.equalsIgnoreCase("true")) unreadOnly = true;
    else if (unreadValue.equalsIgnoreCase("false")) unreadOnly = false;
    else throw validation("unreadOnly", "请使用 true 或 false");

    int limit = parsePositiveInteger(request.getParameter("limit"), DEFAULT_PAGE_SIZE, "limit");
    if (limit > MAX_PAGE_SIZE) throw validation("limit", "每页最多 100 条");
    String binding = "notifications\n" + userId + "\n" + unreadOnly;
    Long beforeId = parseNotificationCursor(request.getParameter("cursor"), binding);
    List<Map<String, Object>> rows =
        mapper.listNotifications(userId, unreadOnly, beforeId, limit + 1);
    boolean hasMore = rows.size() > limit;
    List<Map<String, Object>> items =
        rows.stream().limit(limit).map(this::notificationItem).toList();
    String nextCursor =
        hasMore
            ? encodeNotificationCursor(
                Long.parseLong(String.valueOf(items.getLast().get("notificationId"))), binding)
            : null;
    Map<String, Object> response = new LinkedHashMap<>();
    response.put("items", items);
    response.put("nextCursor", nextCursor);
    response.put("unreadCount", mapper.unreadNotificationCount(userId));
    return response;
  }

  @Override
  public Map<String, Object> markNotificationRead(String value, long userId) {
    long notificationId = parseNotificationId(value, "id");
    List<Map<String, Object>> before = mapper.notificationReadState(userId, notificationId);
    if (before.isEmpty()) notFound();
    mapper.markNotificationRead(userId, notificationId);
    Map<String, Object> current = mapper.notificationReadState(userId, notificationId).getFirst();
    return Map.of(
        "notificationId", Long.toString(notificationId),
        "readAt", instant(current.get("readAt")));
  }

  @Override
  public Map<String, Object> markNotificationsRead(JsonNode request, long userId) {
    if (request == null || !request.path("throughId").isString())
      throw validation("throughId", "请提供通知边界 ID");
    long throughId = parseNotificationId(request.path("throughId").asString(), "throughId");
    mapper.markNotificationsReadThrough(userId, throughId);
    return Map.of("unreadCount", mapper.unreadNotificationCount(userId));
  }

  private Map<String, Object> notificationItem(Map<String, Object> row) {
    Map<String, Object> item = new LinkedHashMap<>();
    item.put("notificationId", String.valueOf(row.get("notificationId")));
    item.put("kind", row.get("kind"));
    item.put("tripId", nullableId(row.get("tripId")));
    item.put("applicationId", nullableId(row.get("applicationId")));
    item.put("reportId", nullableId(row.get("reportId")));
    item.put("contactRequestId", nullableId(row.get("contactRequestId")));
    item.put("contactCardId", nullableId(row.get("contactCardId")));
    item.put("createdAt", instant(row.get("createdAt")));
    item.put("readAt", instant(row.get("readAt")));
    return item;
  }

  private static String nullableId(Object value) {
    return value == null ? null : String.valueOf(value);
  }

  private String encodeNotificationCursor(long beforeId, String binding) {
    String token = beforeId + ":" + java.util.HexFormat.of().formatHex(digest(binding));
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(token.getBytes(StandardCharsets.US_ASCII));
  }

  private Long parseNotificationCursor(String cursor, String binding) {
    if (cursor == null || cursor.isBlank()) return null;
    try {
      String[] parts =
          new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.US_ASCII)
              .split(":", CURSOR_PART_COUNT);
      long value = Long.parseLong(parts[0]);
      String expected = java.util.HexFormat.of().formatHex(digest(binding));
      if (value < 1
          || parts.length != CURSOR_PART_COUNT
          || !MessageDigest.isEqual(
              parts[1].getBytes(StandardCharsets.US_ASCII),
              expected.getBytes(StandardCharsets.US_ASCII))) throw new IllegalArgumentException();
      return value;
    } catch (RuntimeException exception) {
      throw validation("cursor", "分页游标无效");
    }
  }

  private static long parseNotificationId(String value, String field) {
    try {
      long id = Long.parseLong(value);
      if (id < 1) throw new NumberFormatException();
      return id;
    } catch (RuntimeException exception) {
      throw validation(field, "通知 ID 无效");
    }
  }

  private static final int REASON_CANCELLED = 2;
  private static final int REASON_CONTACT_INVALID = 3;
  private static final int REASON_APPLICATION_CANCELLED = 4;
  private static final ZoneId PILOT_ZONE = ZoneId.of("Asia/Shanghai");
  private static final int TIME_EXACT = 1;
  private static final int TIME_WINDOW = 2;
  private static final int TIME_ARRIVE_BY = 3;
  private static final int TRAVEL_TAXI = 1;
  private static final int TRAVEL_HAS_CAR = 2;
  private static final int TRAVEL_EITHER = 3;
  private static final int DEFAULT_PAGE_SIZE = 20;
  private static final int MAX_PAGE_SIZE = 100;
  private static final int MAX_KEY_BYTES = 128;
  private static final int CREATED_STATUS = 201;
  private static final int LOCATION_MAX_LENGTH = 120;
  private static final int NOTES_MAX_LENGTH = 1000;
  private static final int COST_NOTES_MAX_LENGTH = 500;
  private static final int CURSOR_PART_COUNT = 2;
  private static final Map<String, Integer> TIME_MODES =
      Map.of("EXACT", TIME_EXACT, "WINDOW", TIME_WINDOW, "ARRIVE_BY", TIME_ARRIVE_BY);
  private static final Map<String, Integer> TRAVEL_MODES =
      Map.of("TAXI", TRAVEL_TAXI, "HAS_CAR", TRAVEL_HAS_CAR, "EITHER", TRAVEL_EITHER);
  private static final Map<Integer, String> TIME_MODE_NAMES =
      Map.of(TIME_EXACT, "EXACT", TIME_WINDOW, "WINDOW", TIME_ARRIVE_BY, "ARRIVE_BY");
  private static final Map<Integer, String> TRAVEL_MODE_NAMES =
      Map.of(TRAVEL_TAXI, "TAXI", TRAVEL_HAS_CAR, "HAS_CAR", TRAVEL_EITHER, "EITHER");
  private static final Map<Integer, String> GENDER_NAMES =
      Map.of(1, "MALE", 2, "FEMALE", 3, "NON_BINARY", 4, "OTHER");

  private final TripMapper mapper;
  private final AuthService auth;
  private final ObjectMapper json;
  private final NotificationEventService events;
  private final TripContactLifecycleService contacts;
  private final TripChatLifecycleService chat;
  private final java.time.Clock clock;

  @Autowired
  public TripServiceImpl(
      TripMapper mapper,
      AuthService auth,
      ObjectMapper json,
      NotificationEventService events,
      TripContactLifecycleService contacts,
      TripChatLifecycleService chat,
      java.time.Clock clock) {
    this.mapper = mapper;
    this.auth = auth;
    this.json = json;
    this.events = events;
    this.contacts = contacts;
    this.chat = chat;
    this.clock = clock;
  }

  @Transactional
  @Override
  public TripDraftResponse createDraft(JsonNode fields) {
    long userId = requireUser();
    JsonNode safeFields = fields == null ? json.createObjectNode() : fields.deepCopy();
    validatePartialFields(safeFields);
    mapper.insertDraft(userId, writeJson(safeFields));
    return draft(mapper.lastInsertedId(), userId);
  }

  @Override
  public TripDraftListResponse listDrafts(HttpServletRequest request) {
    long userId = requireUser();
    int limit = parsePositiveInteger(request.getParameter("limit"), DEFAULT_PAGE_SIZE, "limit");
    if (limit > MAX_PAGE_SIZE) throw validation("limit", "每页最多 100 条");
    String binding = "drafts\n" + userId;
    int offset = parseCursor(request.getParameter("cursor"), binding);
    List<Map<String, Object>> rows = mapper.listDrafts(userId, limit + 1, offset);
    boolean hasMore = rows.size() > limit;
    List<TripDraftResponse> drafts = rows.stream().limit(limit).map(this::draft).toList();
    return new TripDraftListResponse(
        drafts, hasMore ? encodeCursor(offset + limit, binding) : null);
  }

  @Override
  public TripDraftResponse getDraft(String id) {
    return draft(parseId(id), requireUser());
  }

  @Transactional
  @Override
  public TripDraftResponse updateDraft(String id, JsonNode request) {
    long userId = requireUser();
    long draftId = parseId(id);
    Map<String, Object> current = findDraft(draftId, userId);
    long version = parseVersion(request == null ? null : request.get("version"));
    if (Long.parseLong(String.valueOf(current.get("version"))) != version)
      throw stateChanged("草稿已在其他位置更新，请刷新后重试");
    JsonNode changes = request == null ? null : request.get("fields");
    validatePartialFields(changes);
    JsonNode merged = readJson((String) current.get("fields"));
    changes
        .properties()
        .forEach(
            entry -> {
              if (entry.getValue().isNull()) ((ObjectNode) merged).remove(entry.getKey());
              else ((ObjectNode) merged).set(entry.getKey(), entry.getValue().deepCopy());
            });
    if (mapper.updateDraft(userId, draftId, version, writeJson(merged)) != 1)
      throw stateChanged("草稿已在其他位置更新，请刷新后重试");
    return draft(draftId, userId);
  }

  @Transactional
  @Override
  public void deleteDraft(String id) {
    long userId = requireUser();
    if (mapper.deleteDraft(userId, parseId(id)) != 1) notFound();
  }

  @Transactional
  @Override
  public TripMutationResponse publishDraft(
      String id, JsonNode request, HttpServletRequest httpRequest) {
    long userId = requireUser();
    long draftId = parseId(id);
    long version = parseVersion(request == null ? null : request.get("version"));
    return publish(
        request,
        "POST /trip-drafts/" + draftId + "/publish",
        httpRequest,
        () -> {
          Map<String, Object> latest = findDraft(draftId, userId);
          if (Long.parseLong(String.valueOf(latest.get("version"))) != version)
            throw stateChanged("草稿已在其他位置更新，请刷新后重试");
          JsonNode fields = readJson((String) latest.get("fields"));
          TripMutationResponse result = createTripRecord(fields, userId);
          if (mapper.deleteDraftAtVersion(userId, draftId, version) != 1)
            throw stateChanged("草稿已在其他位置更新，请刷新后重试");
          return result;
        });
  }

  @Transactional
  @Override
  public TripMutationResponse createTrip(JsonNode fields, HttpServletRequest httpRequest) {
    long userId = requireUser();
    JsonNode safeFields = fields == null ? json.createObjectNode() : fields.deepCopy();
    return publish(
        safeFields, "POST /trips", httpRequest, () -> createTripRecord(safeFields, userId));
  }

  @Override
  public TripListResponse listTrips(HttpServletRequest request) {
    long userId = requireUser();
    String origin = searchQuery(request.getParameter("origin"));
    String destination = searchQuery(request.getParameter("destination"));
    String date = cleanQuery(request.getParameter("date"));
    String from = cleanQuery(request.getParameter("from"));
    String to = cleanQuery(request.getParameter("to"));
    Integer travelMode = parseEnum(request.getParameter("travelMode"), TRAVEL_MODES, "travelMode");
    Integer minSeats = parsePositiveInteger(request.getParameter("minSeats"), 1, "minSeats");
    String sort = cleanQuery(request.getParameter("sort"));
    if (sort == null) sort = "MATCH";
    if (!sort.equals("MATCH") && !sort.equals("DEPARTURE")) throw validation("sort", "排序方式无效");
    int limit = parsePositiveInteger(request.getParameter("limit"), DEFAULT_PAGE_SIZE, "limit");
    if (limit > MAX_PAGE_SIZE) throw validation("limit", "每页最多 100 条");
    String cursorBinding =
        String.join(
            "\n",
            Long.toString(userId),
            String.valueOf(origin),
            String.valueOf(destination),
            String.valueOf(date),
            String.valueOf(from),
            String.valueOf(to),
            String.valueOf(travelMode),
            String.valueOf(minSeats),
            sort);
    int offset = parseCursor(request.getParameter("cursor"), cursorBinding);
    if (date != null) {
      try {
        LocalDate.parse(date);
      } catch (RuntimeException exception) {
        throw validation("date", "日期格式无效");
      }
    }
    Timestamp fromTime = parseQueryTime(from, "from");
    Timestamp toTime = parseQueryTime(to, "to");
    if (fromTime != null && toTime != null && fromTime.after(toTime))
      throw validation("to", "出发时间筛选范围无效");
    List<Map<String, Object>> rows =
        mapper.listTrips(
            userId,
            origin,
            destination,
            date,
            fromTime,
            toTime,
            travelMode,
            minSeats,
            sort,
            limit + 1,
            offset);
    boolean hasMore = rows.size() > limit;
    List<TripSummaryResponse> items = rows.stream().limit(limit).map(this::summary).toList();
    String nextCursor = hasMore ? encodeCursor(offset + limit, cursorBinding) : null;
    return new TripListResponse(items, nextCursor);
  }

  @Override
  public com.waygo.trip.dto.response.PlaceCatalogResponse listPlaces(HttpServletRequest request) {
    long user = requireUser();
    String q = cleanQuery(request.getParameter("q"));
    if (q != null) q = searchText(q);
    int limit = parsePositiveInteger(request.getParameter("limit"), DEFAULT_PAGE_SIZE, "limit");
    if (limit > MAX_PAGE_SIZE) throw validation("limit", "每页最多 100 条");
    String binding = "places:" + user + ":" + q + ":" + limit;
    int offset = parseCursor(request.getParameter("cursor"), binding);
    var rows = mapper.listPlaces(q, limit + 1, offset);
    return new com.waygo.trip.dto.response.PlaceCatalogResponse(
        rows.stream()
            .limit(limit)
            .map(
                row ->
                    new com.waygo.trip.dto.response.PlaceCatalogResponse.Item(
                        row.get("id").toString(), (String) row.get("name")))
            .toList(),
        rows.size() > limit ? encodeCursor(offset + limit, binding) : null);
  }

  @Override
  public TripDetailResponse getTrip(String id) {
    long userId = requireUser();
    long tripId = parseId(id);
    List<Map<String, Object>> rows = mapper.findTrip(tripId, userId);
    if (rows.isEmpty()) notFound();
    Map<String, Object> row = rows.getFirst();
    int confirmed = number(row, "confirmedCount");
    int capacity = number(row, "capacity");
    return new TripDetailResponse(
        place(row, "origin"),
        place(row, "destination"),
        TIME_MODE_NAMES.get(number(row, "timeMode")),
        instant(row.get("departureStart")),
        instant(row.get("departureEnd")),
        instant(row.get("arrivalDeadline")),
        TRAVEL_MODE_NAMES.get(number(row, "travelMode")),
        number(row, "desiredCompanions"),
        nullableNumber(row.get("passengerSeats")),
        Long.toString(tripId),
        (String) row.get("version"),
        (String) row.get("status"),
        bool(row.get("paused")),
        capacity,
        confirmed,
        Math.max(0, capacity - confirmed),
        owner(row),
        (String) row.get("notes"),
        (String) row.get("costNotes"),
        instant(row.get("updatedAt")),
        (String) row.get("groupConversationId"),
        (String) row.get("viewerApplicationStatus"));
  }

  @Override
  public TripMemberListResponse listMembers(String id, HttpServletRequest request) {
    long userId = requireUser();
    long tripId = parseId(id);
    if (mapper.canListMembers(tripId, userId) != 1) notFound();
    int limit = parsePositiveInteger(request.getParameter("limit"), DEFAULT_PAGE_SIZE, "limit");
    if (limit > MAX_PAGE_SIZE) throw validation("limit", "每页最多 100 条");
    String binding = "trip-members\n" + userId + "\n" + tripId;
    int offset = parseCursor(request.getParameter("cursor"), binding);
    List<Map<String, Object>> rows = mapper.listMembers(tripId, userId, limit + 1, offset);
    boolean more = rows.size() > limit;
    return new TripMemberListResponse(
        rows.stream()
            .limit(limit)
            .map(
                row ->
                    new TripMemberListResponse.Member(
                        String.valueOf(row.get("participationId")),
                        String.valueOf(row.get("userId")),
                        String.valueOf(row.get("role")),
                        (String) row.get("nickname")))
            .toList(),
        more ? encodeCursor(offset + limit, binding) : null);
  }

  @Override
  public MyTripsResponse listMyTrips(HttpServletRequest request) {
    long userId = requireUser();
    String role = cleanQuery(request.getParameter("role"));
    String scope = cleanQuery(request.getParameter("scope"));
    if (role != null && !role.equals("OWNER") && !role.equals("MEMBER"))
      throw validation("role", "角色筛选无效");
    if (scope != null && !scope.equals("CURRENT") && !scope.equals("HISTORY"))
      throw validation("scope", "行程范围无效");
    int limit = parsePositiveInteger(request.getParameter("limit"), DEFAULT_PAGE_SIZE, "limit");
    if (limit > MAX_PAGE_SIZE) throw validation("limit", "每页最多 100 条");
    String binding =
        String.join("\n", Long.toString(userId), String.valueOf(role), String.valueOf(scope));
    int offset = parseCursor(request.getParameter("cursor"), binding);
    List<Map<String, Object>> rows = mapper.listMyTrips(userId, role, scope, limit + 1, offset);
    boolean hasMore = rows.size() > limit;
    List<MyTripResponse> items =
        rows.stream()
            .limit(limit)
            .map(
                row ->
                    new MyTripResponse(
                        (String) row.get("tripId"),
                        (String) row.get("participationId"),
                        (String) row.get("role"),
                        (String) row.get("status"),
                        (String) row.get("originText"),
                        (String) row.get("destinationText"),
                        instant(row.get("departureStart")),
                        instant(row.get("departureEnd")),
                        (String) row.get("endReason"),
                        bool(row.get("canLeave")),
                        (String) row.get("groupConversationId"),
                        (String) row.get("version"),
                        bool(row.get("paused")),
                        number(row, "capacity"),
                        number(row, "confirmedCount"),
                        number(row, "remainingSeats")))
            .toList();
    String nextCursor = hasMore ? encodeCursor(offset + limit, binding) : null;
    return new MyTripsResponse(items, nextCursor);
  }

  @Transactional
  @Override
  public TripMutationResponse pauseTrip(String id, HttpServletRequest httpRequest) {
    long tripId = parseId(id);
    return publish(
        json.createObjectNode(),
        "POST /trips/" + tripId + "/pause",
        httpRequest,
        () -> setPaused(id, true));
  }

  @Transactional
  @Override
  public TripMutationResponse resumeTrip(String id, HttpServletRequest httpRequest) {
    long tripId = parseId(id);
    return publish(
        json.createObjectNode(),
        "POST /trips/" + tripId + "/resume",
        httpRequest,
        () -> setPaused(id, false));
  }

  private TripMutationResponse setPaused(String id, boolean paused) {
    long userId = requireUser();
    long tripId = parseId(id);
    mapper.lockSchedule(userId);
    Map<String, Object> row = one(mapper.findTripForUpdate(tripId));
    if (number(row, "ownerId") != userId)
      throw new ApiError(ApiStatus.FORBIDDEN, "FORBIDDEN", "无权操作该行程");
    ensureActive(row);
    long version = number(row, "version");
    if (mapper.updatePaused(tripId, paused, version) != 1) throw stateChanged("行程状态已变化，请刷新后重试");
    return mutation(tripId, version + 1, paused, row);
  }

  @Transactional
  @Override
  public TripMutationResponse cancelTrip(
      String id, JsonNode request, HttpServletRequest httpRequest) {
    long tripId = parseId(id);
    JsonNode body = request == null ? json.createObjectNode() : request;
    return publish(
        body, "POST /trips/" + tripId + "/cancel", httpRequest, () -> cancelTripInternal(id, body));
  }

  private TripMutationResponse cancelTripInternal(String id, JsonNode request) {
    if (request == null || !request.path("confirmed").asBoolean(false))
      throw validation("confirmed", "请确认取消行程");
    long userId = requireUser();
    long tripId = parseId(id);
    mapper.lockSchedule(userId);
    Map<String, Object> row = one(mapper.findTripForUpdate(tripId));
    if (number(row, "ownerId") != userId)
      throw new ApiError(ApiStatus.FORBIDDEN, "FORBIDDEN", "无权操作该行程");
    ensureActive(row);
    return cancelLocked(tripId, row, false);
  }

  @Override
  @Transactional
  public TripMutationResponse cancelByAdministrator(long tripId, Instant now) {
    Long owner = mapper.ownerId(tripId);
    if (owner == null) throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "行程不存在");
    mapper.lockSchedule(owner);
    var row = one(mapper.findTripForUpdate(tripId));
    Object end = row.get("departureEnd");
    // Recheck after waiting for schedule/trip locks, rather than using a stale request timestamp.
    Instant lockedAt = clock.instant();
    if (lockedAt.isAfter(now)) now = lockedAt;
    Instant deadline =
        end instanceof java.util.Date date
            ? date.toInstant()
            : ((LocalDateTime) end).toInstant(ZoneOffset.UTC);
    if (number(row, "status") != 1 || !deadline.isAfter(now)) throw stateChanged("行程已终止或过期");
    return cancelLocked(tripId, row, true);
  }

  private TripMutationResponse cancelLocked(
      long tripId, Map<String, Object> row, boolean notifyOwner) {
    long version = number(row, "version");
    List<Map<String, Object>> members = mapper.currentMembers(tripId);
    List<Map<String, Object>> pendingRows = mapper.pendingApplications(tripId);
    for (Map<String, Object> pending : pendingRows) {
      long applicationId = number(pending, "id");
      if (mapper.terminateApplication(applicationId, REASON_APPLICATION_CANCELLED) == 1)
        mapper.removeCurrentApplication(applicationId);
    }
    mapper.endTripParticipations(tripId, REASON_CANCELLED);
    mapper.removeTripCurrentParticipations(tripId);
    contacts.invalidate(tripId, REASON_CONTACT_INVALID);
    if (mapper.cancelTrip(tripId, version) != 1) throw stateChanged("行程状态已变化，请刷新后重试");
    chat.tripEnded(tripId, false);
    long eventId = events.createEvent("TRIP_CANCELLED", tripId);
    if (notifyOwner) events.notifyUser(number(row, "ownerId"), tripId, eventId, "TRIP_CANCELLED");
    events.notifyMembers(members, tripId, eventId, "TRIP_CANCELLED");
    for (Map<String, Object> pending : pendingRows)
      events.notifyUser(number(pending, "userId"), tripId, eventId, "TRIP_CANCELLED");
    return new TripMutationResponse(
        Long.toString(tripId),
        Long.toString(version + 1),
        "CANCELLED",
        false,
        number(row, "capacity"),
        0,
        number(row, "capacity"));
  }

  @Transactional
  @Override
  public TripMutationResponse updateTrip(
      String id, JsonNode request, HttpServletRequest httpRequest) {
    long tripId = parseId(id);
    JsonNode body = request == null ? json.createObjectNode() : request;
    return publish(body, "PATCH /trips/" + tripId, httpRequest, () -> updateTripInternal(id, body));
  }

  private TripMutationResponse updateTripInternal(String id, JsonNode request) {
    long userId = requireUser();
    long tripId = parseId(id);
    mapper.lockSchedule(userId);
    Map<String, Object> row = one(mapper.findTripForUpdate(tripId));
    if (number(row, "ownerId") != userId)
      throw new ApiError(ApiStatus.FORBIDDEN, "FORBIDDEN", "无权操作该行程");
    ensureActive(row);
    long version = parseVersion(request == null ? null : request.get("version"));
    if (version != number(row, "version")) throw stateChanged("行程已更新，请刷新后重试");
    boolean hasMembers = !mapper.currentMembers(tripId).isEmpty();
    boolean critical =
        request != null
            && (request.has("origin")
                || request.has("destination")
                || request.has("timeMode")
                || request.has("departureStart")
                || request.has("departureEnd")
                || request.has("arrivalDeadline")
                || request.has("travelMode")
                || request.has("desiredCompanions")
                || request.has("passengerSeats"));
    if (hasMembers && critical) throw stateChanged("已有确认成员，只能修改备注和费用说明");
    JsonNode merged = lifecycleFields(row, request);
    java.util.Set<String> preserved = new java.util.HashSet<>();
    for (String field : java.util.List.of("origin", "destination")) {
      JsonNode change = request == null ? null : request.get(field);
      Object previousId = row.get(field + "PlaceId");
      if (change == null
          || (previousId != null
              && change.isObject()
              && !change.has("text")
              && change.path("placeId").asText().equals(previousId.toString()))) {
        ((ObjectNode) merged).putObject(field).put("text", String.valueOf(row.get(field + "Text")));
        preserved.add(field);
      }
    }
    Map<String, Object> fields = validateTrip(merged);
    for (String field : preserved) fields.put(field + "PlaceId", row.get(field + "PlaceId"));
    if (!hasMembers) {
      boolean conflict =
          mapper
              .findTimeConflict(
                  userId,
                  (Timestamp) fields.get("departureStart"),
                  (Timestamp) fields.get("departureEnd"))
              .stream()
              .anyMatch(candidate -> number(candidate, "id") != tripId);
      if (conflict) throw new ApiError(ApiStatus.CONFLICT, "TIME_CONFLICT", "该时间与本人已有行程冲突");
    }
    if (mapper.updateTripFields(tripId, version, fields) != 1) throw stateChanged("行程已更新，请刷新后重试");
    long updateEvent = events.createEvent("TRIP_UPDATED", tripId);
    events.notifyMembers(mapper.currentMembers(tripId), tripId, updateEvent, "TRIP_UPDATED");
    for (Map<String, Object> pending : mapper.pendingApplications(tripId))
      events.notifyUser(number(pending, "userId"), tripId, updateEvent, "TRIP_UPDATED");
    return new TripMutationResponse(
        Long.toString(tripId),
        Long.toString(version + 1),
        "ACTIVE",
        bool(row.get("paused")),
        number(row, "capacity"),
        number(row, "confirmed"),
        number(row, "capacity") - number(row, "confirmed"));
  }

  private JsonNode lifecycleFields(Map<String, Object> row, JsonNode request) {
    ObjectNode result = json.createObjectNode();
    result.putObject("origin").put("text", String.valueOf(row.get("originText")));
    result.putObject("destination").put("text", String.valueOf(row.get("destinationText")));
    result.put("timeMode", TIME_MODE_NAMES.get(number(row, "timeMode")));
    result.put("travelMode", TRAVEL_MODE_NAMES.get(number(row, "travelMode")));
    result.put("departureStart", instant(row.get("departureStart")));
    result.put("departureEnd", instant(row.get("departureEnd")));
    if (row.get("arrivalDeadline") != null)
      result.put("arrivalDeadline", instant(row.get("arrivalDeadline")));
    result.put("desiredCompanions", number(row, "desiredCompanions"));
    if (row.get("passengerSeats") != null)
      result.put("passengerSeats", number(row, "passengerSeats"));
    if (row.get("notes") != null) result.put("notes", String.valueOf(row.get("notes")));
    if (row.get("costNotes") != null) result.put("costNotes", String.valueOf(row.get("costNotes")));
    if (request != null)
      request
          .properties()
          .forEach(
              e -> {
                if (!e.getKey().equals("version")) result.set(e.getKey(), e.getValue());
              });
    return result;
  }

  private TripMutationResponse mutation(
      long tripId, long version, boolean paused, Map<String, Object> row) {
    int capacity = number(row, "capacity");
    int confirmed = number(row, "confirmed");
    return new TripMutationResponse(
        Long.toString(tripId),
        Long.toString(version),
        "ACTIVE",
        paused,
        capacity,
        confirmed,
        Math.max(0, capacity - confirmed));
  }

  private void ensureActive(Map<String, Object> row) {
    Object departureEnd = row.get("departureEnd");
    long endMillis =
        departureEnd instanceof java.util.Date date
            ? date.getTime()
            : LocalDateTime.parse(String.valueOf(departureEnd).replace(" ", "T"))
                .toInstant(ZoneOffset.UTC)
                .toEpochMilli();
    if (number(row, "status") != 1 || endMillis <= System.currentTimeMillis())
      throw new ApiError(ApiStatus.CONFLICT, "TRIP_EXPIRED", "行程已结束");
  }

  private TripMutationResponse publish(
      JsonNode requestBody,
      String route,
      HttpServletRequest request,
      java.util.function.Supplier<TripMutationResponse> action) {
    long userId = requireUser();
    String keyValue = request.getHeader("Idempotency-Key");
    if (keyValue == null
        || keyValue.isEmpty()
        || keyValue.length() > MAX_KEY_BYTES
        || !StandardCharsets.US_ASCII.newEncoder().canEncode(keyValue))
      throw validation("Idempotency-Key", "请提供 1–128 字节 ASCII 幂等键");
    byte[] routeKey = route.getBytes(StandardCharsets.US_ASCII);
    byte[] key = keyValue.getBytes(StandardCharsets.US_ASCII);
    byte[] digest = digest(route + "\n" + writeJson(requestBody));
    mapper.lockSchedule(userId);
    List<Map<String, Object>> previous = mapper.findIdempotency(userId, routeKey, key);
    if (!previous.isEmpty()) {
      Map<String, Object> saved = previous.getFirst();
      if (!MessageDigest.isEqual((byte[]) saved.get("digest"), digest))
        throw new ApiError(ApiStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", "该幂等键已用于不同请求");
      return readResponse((String) saved.get("summary"));
    }
    mapper.deleteExpiredIdempotency(userId, routeKey, key);
    TripMutationResponse response = action.get();
    mapper.insertIdempotency(
        userId, routeKey, key, digest, CREATED_STATUS, writeJson(json.valueToTree(response)));
    return response;
  }

  private TripMutationResponse createTripRecord(JsonNode source, long userId) {
    Map<String, Object> fields = validateTrip(source);
    Timestamp departureStart = (Timestamp) fields.get("departureStart");
    Timestamp departureEnd = (Timestamp) fields.get("departureEnd");
    if (!departureEnd.toInstant().isAfter(Instant.now()))
      throw new ApiError(ApiStatus.CONFLICT, "TRIP_EXPIRED", "出发时间窗口已结束");
    if (!mapper.findTimeConflict(userId, departureStart, departureEnd).isEmpty())
      throw new ApiError(ApiStatus.CONFLICT, "TIME_CONFLICT", "该时间与本人已有行程冲突");
    mapper.insertTrip(userId, fields);
    long tripId = mapper.lastInsertedId();
    mapper.insertOwnerParticipation(tripId, userId);
    mapper.insertCurrentParticipation(tripId, userId);
    return new TripMutationResponse(
        Long.toString(tripId),
        "1",
        "ACTIVE",
        false,
        (int) fields.get("capacity"),
        0,
        (int) fields.get("capacity"));
  }

  private Map<String, Object> validateTrip(JsonNode fields) {
    validatePartialFields(fields);
    if (fields == null || !fields.isObject()) throw validation("fields", "请填写完整行程");
    Map<String, Object> result = new LinkedHashMap<>();
    PlaceInput origin = placeInput(fields.get("origin"), "origin");
    PlaceInput destination = placeInput(fields.get("destination"), "destination");
    result.put("originPlaceId", origin.id());
    result.put("destinationPlaceId", destination.id());
    result.put("originText", origin.name());
    result.put("destinationText", destination.name());
    result.put("originSearch", searchText(origin.name()));
    result.put("destinationSearch", searchText(destination.name()));
    String timeMode = text(fields, "timeMode");
    String travelMode = text(fields, "travelMode");
    Integer timeCode = TIME_MODES.get(timeMode);
    Integer travelCode = TRAVEL_MODES.get(travelMode);
    if (timeCode == null) throw validation("timeMode", "请选择有效的时间模式");
    if (travelCode == null) throw validation("travelMode", "请选择有效的出行方式");
    Timestamp start = timestamp(fields, "departureStart", true);
    Timestamp end = timestamp(fields, "departureEnd", true);
    if (timeCode == TIME_EXACT && !start.equals(end))
      throw validation("departureEnd", "精确时间的起止时间必须相同");
    if (timeCode != TIME_EXACT && !end.after(start))
      throw validation("departureEnd", "最晚出发时间必须晚于最早出发时间");
    Timestamp arrival = timestamp(fields, "arrivalDeadline", false);
    if (timeCode == TIME_ARRIVE_BY && (arrival == null || arrival.before(end)))
      throw validation("arrivalDeadline", "最晚到达时间不能早于最晚出发时间");
    if (timeCode != TIME_ARRIVE_BY && arrival != null)
      throw validation("arrivalDeadline", "该时间模式不能填写最晚到达时间");
    int companions = positiveInt(fields.get("desiredCompanions"), "desiredCompanions");
    Integer seats = nullablePositiveInt(fields.get("passengerSeats"), "passengerSeats");
    if (travelCode == TRAVEL_HAS_CAR && seats == null)
      throw validation("passengerSeats", "已有车辆时请填写乘客座位数");
    if (travelCode != TRAVEL_HAS_CAR && seats != null)
      throw validation("passengerSeats", "只有已有车辆行程可填写乘客座位数");
    int capacity = travelCode == TRAVEL_HAS_CAR ? Math.min(companions, seats) : companions;
    result.put("timeMode", timeCode);
    result.put("travelMode", travelCode);
    result.put("departureStart", start);
    result.put("departureEnd", end);
    result.put("arrivalDeadline", arrival);
    result.put("desiredCompanions", companions);
    result.put("passengerSeats", seats);
    result.put("tripDate", Date.valueOf(start.toInstant().atZone(PILOT_ZONE).toLocalDate()));
    result.put("notes", optionalText(fields, "notes", NOTES_MAX_LENGTH));
    result.put("costNotes", optionalText(fields, "costNotes", COST_NOTES_MAX_LENGTH));
    result.put("capacity", capacity);
    return result;
  }

  private void validatePartialFields(JsonNode fields) {
    if (fields == null) throw validation("fields", "请提供行程字段");
    if (!fields.isObject()) throw validation("fields", "行程字段必须是对象");
    List<String> allowed =
        List.of(
            "origin",
            "destination",
            "timeMode",
            "departureStart",
            "departureEnd",
            "arrivalDeadline",
            "travelMode",
            "desiredCompanions",
            "passengerSeats",
            "notes",
            "costNotes");
    fields
        .properties()
        .forEach(
            entry -> {
              String key = entry.getKey();
              JsonNode value = entry.getValue();
              if (!allowed.contains(key)) throw validation(key, "字段不受支持");
              if (value.isNull()) return;
              if (key.equals("origin") || key.equals("destination")) validateDraftPlace(value, key);
              else if (key.equals("timeMode")
                  && (!value.isString() || !TIME_MODES.containsKey(value.asString())))
                throw validation(key, "时间模式无效");
              else if (key.equals("travelMode")
                  && (!value.isString() || !TRAVEL_MODES.containsKey(value.asString())))
                throw validation(key, "出行方式无效");
              else if (key.equals("departureStart")
                  || key.equals("departureEnd")
                  || key.equals("arrivalDeadline")) parseTimestamp(value, key);
              else if (key.equals("desiredCompanions") || key.equals("passengerSeats"))
                positiveInt(value, key);
              else if (key.equals("notes")) {
                if (!value.isString()) throw validation(key, "内容必须是文本");
                optionalText(value.asString(), key, NOTES_MAX_LENGTH);
              } else if (key.equals("costNotes")) {
                if (!value.isString()) throw validation(key, "内容必须是文本");
                optionalText(value.asString(), key, COST_NOTES_MAX_LENGTH);
              }
            });
  }

  private PlaceInput placeInput(JsonNode value, String field) {
    if (value == null || !value.isObject()) throw validation(field, "请填写地点");
    JsonNode id = value.get("placeId");
    JsonNode text = value.get("text");
    if (id != null && !id.isNull() && text != null && !text.isNull())
      throw validation(field, "地点只能选择地点库或输入自定义文本");
    if (id != null && !id.isNull()) {
      long placeId = parseId(id.asString());
      List<Map<String, Object>> places = mapper.findPlace(placeId);
      if (places.isEmpty()) throw validation(field, "该地点不可用，请重新选择");
      return new PlaceInput(placeId, (String) places.getFirst().get("name"));
    }
    if (text == null || !text.isString()) throw validation(field, "请填写地点文字");
    String name = text.asString().trim();
    if (name.isEmpty() || name.length() > LOCATION_MAX_LENGTH)
      throw validation(field, "地点长度须为 1–120 字");
    return new PlaceInput(null, name);
  }

  private void validateDraftPlace(JsonNode value, String field) {
    if (value == null || !value.isObject()) throw validation(field, "地点格式无效");
    JsonNode id = value.get("placeId");
    JsonNode text = value.get("text");
    if (id != null && !id.isNull()) {
      if (!id.isString() || text != null && !text.isNull()) throw validation(field, "地点格式无效");
      parseId(id.asText());
      return;
    }
    if (text == null || text.isNull()) return;
    if (!text.isString() || text.asString().length() > LOCATION_MAX_LENGTH)
      throw validation(field, "地点长度不能超过 120 字");
  }

  private TripDraftResponse draft(long draftId, long userId) {
    return draft(findDraft(draftId, userId));
  }

  private TripDraftResponse draft(Map<String, Object> row) {
    return new TripDraftResponse(
        (String) row.get("draftId"),
        (String) row.get("version"),
        readJson((String) row.get("fields")));
  }

  private Map<String, Object> findDraft(long draftId, long userId) {
    List<Map<String, Object>> rows = mapper.findDraft(userId, draftId);
    if (rows.isEmpty()) notFound();
    return rows.getFirst();
  }

  private static Map<String, Object> one(List<Map<String, Object>> rows) {
    if (rows.isEmpty()) throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "资源不存在");
    return rows.getFirst();
  }

  private TripSummaryResponse summary(Map<String, Object> row) {
    return new TripSummaryResponse(
        Long.toString(number(row, "id")),
        place(row, "origin"),
        place(row, "destination"),
        instant(row.get("departureStart")),
        instant(row.get("departureEnd")),
        TRAVEL_MODE_NAMES.get(number(row, "travelMode")),
        number(row, "remainingSeats"),
        owner(row));
  }

  private TripSummaryResponse.PlaceValue place(Map<String, Object> row, String prefix) {
    Object id = row.get(prefix + "PlaceId");
    return new TripSummaryResponse.PlaceValue(
        id == null ? null : String.valueOf(id), (String) row.get(prefix + "Text"));
  }

  private PublicProfileResponse owner(Map<String, Object> row) {
    Object gender = row.get("gender");
    String genderName =
        gender instanceof Number number ? GENDER_NAMES.get(number.intValue()) : null;
    String userId =
        row.containsKey("ownerId")
            ? String.valueOf(row.get("ownerId"))
            : String.valueOf(row.get("owner_id"));
    Object avatarKey = row.get("avatarKey");
    return new PublicProfileResponse(
        userId,
        (String) row.get("nickname"),
        (String) row.get("school"),
        (String) row.get("college"),
        genderName,
        avatarKey == null ? null : "/api/v1/users/" + userId + "/avatar");
  }

  private TripMutationResponse readResponse(String value) {
    try {
      return json.readValue(value, TripMutationResponse.class);
    } catch (JacksonException exception) {
      throw new IllegalStateException("Could not read stored trip response", exception);
    }
  }

  private JsonNode readJson(String value) {
    try {
      return json.readTree(value);
    } catch (JacksonException exception) {
      throw new IllegalStateException("Could not read stored trip fields", exception);
    }
  }

  private String writeJson(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (JacksonException exception) {
      throw new IllegalStateException("Could not serialize trip data", exception);
    }
  }

  private byte[] digest(String value) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 is unavailable", exception);
    }
  }

  private long requireUser() {
    auth.requireEligibleUser();
    return SecurityContext.userId();
  }

  private static Timestamp timestamp(JsonNode fields, String key, boolean required) {
    JsonNode value = fields.get(key);
    if (value == null || value.isNull()) {
      if (required) throw validation(key, "请填写有效时间");
      return null;
    }
    return parseTimestamp(value, key);
  }

  private static Timestamp parseTimestamp(JsonNode value, String key) {
    if (!value.isString()) throw validation(key, "时间格式无效");
    try {
      return Timestamp.from(OffsetDateTime.parse(value.asString()).toInstant());
    } catch (RuntimeException exception) {
      throw validation(key, "请使用带时区的 ISO 8601 时间");
    }
  }

  private static Timestamp parseQueryTime(String value, String key) {
    if (value == null) return null;
    try {
      return Timestamp.from(OffsetDateTime.parse(value).toInstant());
    } catch (RuntimeException exception) {
      throw validation(key, "请使用带时区的 ISO 8601 时间");
    }
  }

  private static int positiveInt(JsonNode value, String key) {
    if (value == null || !value.isIntegralNumber() || !value.canConvertToInt() || value.asInt() < 1)
      throw validation(key, "请输入正整数");
    return value.asInt();
  }

  private static Integer nullablePositiveInt(JsonNode value, String key) {
    return value == null || value.isNull() ? null : positiveInt(value, key);
  }

  private static Integer parsePositiveInteger(String value, int defaultValue, String key) {
    if (value == null || value.isBlank()) return defaultValue;
    try {
      int parsed = Integer.parseInt(value);
      if (parsed < 1) throw new NumberFormatException();
      return parsed;
    } catch (NumberFormatException exception) {
      throw validation(key, "请输入正整数");
    }
  }

  private static Integer parseEnum(String value, Map<String, Integer> values, String key) {
    if (value == null || value.isBlank()) return null;
    Integer parsed = values.get(value);
    if (parsed == null) throw validation(key, "筛选值无效");
    return parsed;
  }

  private static String text(JsonNode fields, String key) {
    JsonNode value = fields.get(key);
    if (value == null || !value.isString()) throw validation(key, "请填写该字段");
    return value.asString();
  }

  private static String optionalText(JsonNode fields, String key, int maxLength) {
    JsonNode value = fields.get(key);
    return value == null || value.isNull() ? null : optionalText(value.asString(), key, maxLength);
  }

  private static String optionalText(String value, String key, int maxLength) {
    if (value == null) return null;
    if (value.length() > maxLength) throw validation(key, "内容过长");
    return value.isBlank() ? null : value;
  }

  private static String cleanQuery(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }

  private static String searchQuery(String value) {
    String cleaned = cleanQuery(value);
    return cleaned == null ? null : cleaned.replaceAll("\\s+", " ");
  }

  private static String searchText(String value) {
    return value.replaceAll("[\\p{javaWhitespace}\\p{Z}]+", " ").strip().toLowerCase(Locale.ROOT);
  }

  private static String instant(Object value) {
    if (value == null) return null;
    if (value instanceof Timestamp timestamp) return timestamp.toInstant().toString();
    if (value instanceof LocalDateTime dateTime)
      return dateTime.toInstant(ZoneOffset.UTC).toString();
    if (value instanceof java.util.Date date) return date.toInstant().toString();
    return value.toString();
  }

  private static int number(Map<String, Object> row, String key) {
    Object value = row.get(key);
    return value instanceof Number number
        ? number.intValue()
        : Integer.parseInt(String.valueOf(value));
  }

  private static Integer nullableNumber(Object value) {
    return value == null
        ? null
        : value instanceof Number number ? number.intValue() : Integer.valueOf(value.toString());
  }

  private static boolean bool(Object value) {
    return value instanceof Boolean flag
        ? flag
        : value instanceof Number number && number.intValue() != 0;
  }

  private static String version(long value) {
    return Long.toString(value);
  }

  private static long parseVersion(JsonNode value) {
    if (value == null || !value.isString()) throw stateChanged("缺少草稿版本，请刷新后重试");
    try {
      long version = Long.parseLong(value.asString());
      if (version < 1) throw new NumberFormatException();
      return version;
    } catch (NumberFormatException exception) {
      throw stateChanged("草稿版本无效，请刷新后重试");
    }
  }

  private static long parseId(String id) {
    try {
      long value = Long.parseLong(id);
      if (value < 1) throw new NumberFormatException();
      return value;
    } catch (RuntimeException exception) {
      notFound();
      return 0;
    }
  }

  private String encodeCursor(int offset, String binding) {
    String token = offset + ":" + java.util.HexFormat.of().formatHex(digest(binding));
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(token.getBytes(StandardCharsets.US_ASCII));
  }

  private int parseCursor(String cursor, String binding) {
    if (cursor == null || cursor.isBlank()) return 0;
    try {
      String[] parts =
          new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.US_ASCII)
              .split(":", CURSOR_PART_COUNT);
      int value = Integer.parseInt(parts[0]);
      String expected = java.util.HexFormat.of().formatHex(digest(binding));
      if (value < 0
          || parts.length != CURSOR_PART_COUNT
          || !MessageDigest.isEqual(
              parts[1].getBytes(StandardCharsets.US_ASCII),
              expected.getBytes(StandardCharsets.US_ASCII))) throw new IllegalArgumentException();
      return value;
    } catch (RuntimeException exception) {
      throw validation("cursor", "分页游标无效");
    }
  }

  private static ApiError validation(String field, String message) {
    return new ApiError(
        ApiStatus.BAD_REQUEST,
        "VALIDATION_FAILED",
        message,
        List.of(Map.of("field", field, "message", message)));
  }

  private static ApiError stateChanged(String message) {
    return new ApiError(ApiStatus.CONFLICT, "STATE_CHANGED", message);
  }

  private static void notFound() {
    throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "资源不存在");
  }

  private record PlaceInput(Long id, String name) {}
}
