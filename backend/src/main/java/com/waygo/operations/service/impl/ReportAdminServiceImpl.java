package com.waygo.operations.service.impl;

import com.waygo.events.service.ReportNotificationService;
import com.waygo.identity.service.PermissionService;
import com.waygo.operations.domain.ReportRules;
import com.waygo.operations.dto.AdminReportResponse.*;
import com.waygo.operations.mapper.ReportAdminMapper;
import com.waygo.operations.service.ReportAdminService;
import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class ReportAdminServiceImpl implements ReportAdminService {
  private static final String QUEUE = "REPORT_QUEUE_READ";
  private static final String ASSIGN = "REPORT_ASSIGN";
  private static final String HANDLE = "REPORT_HANDLE";
  private static final int MAX_PAGE = 100;
  private static final int MAX_TEXT = 1000;
  private static final int MAX_KEY = 128;
  private static final int PENDING = 1;
  private static final int PROCESSING = 2;
  private static final int CLOSED = 3;
  private static final Map<Integer, String> STATES =
      Map.of(PENDING, "PENDING", PROCESSING, "PROCESSING", CLOSED, "CLOSED");
  private static final Map<Integer, String> KINDS =
      Map.of(1, "USER", 2, "TRIP", 3, "MESSAGE", 4, "FEEDBACK");
  private final ReportAdminMapper mapper;
  private final PermissionService permissions;
  private final ReportNotificationService notifications;
  private final ObjectMapper json;

  public ReportAdminServiceImpl(
      ReportAdminMapper mapper,
      PermissionService permissions,
      ReportNotificationService notifications,
      ObjectMapper json) {
    this.mapper = mapper;
    this.permissions = permissions;
    this.notifications = notifications;
    this.json = json;
  }

  @Override
  public Page<Summary> queue(
      long actor, String status, String assignee, String unassigned, int limit, String cursor) {
    permissions.require(actor, QUEUE);
    pageSize(limit);
    Integer state = null;
    if (status != null && !status.isEmpty())
      state =
          STATES.entrySet().stream()
              .filter(e -> e.getValue().equals(status))
              .map(Map.Entry::getKey)
              .findFirst()
              .orElseThrow(ReportRules::invalid);
    Long handler = assignee == null ? null : ReportRules.positiveId(assignee);
    Boolean vacant = null;
    if (unassigned != null) {
      if (handler != null || !Set.of("true", "false").contains(unassigned))
        throw ReportRules.invalid();
      vacant = Boolean.valueOf(unassigned);
    }
    String binding =
        "admin-reports:" + actor + ":" + state + ":" + handler + ":" + vacant + ":" + limit + ":";
    Long before = edge(cursor, binding);
    var rows = mapper.queue(state, handler, vacant, before, limit + 1);
    boolean more = rows.size() > limit;
    var page = rows.subList(0, Math.min(limit, rows.size()));
    return new Page<>(
        page.stream()
            .map(
                r ->
                    new Summary(
                        id(r, "id"),
                        kind(r),
                        state(r),
                        id(r, "assignee_id"),
                        time(r.get("created_at"))))
            .toList(),
        more ? cursor(binding, id(page.getLast(), "id")) : null);
  }

  @Override
  public Page<Handler> handlers(long actor, int limit, String cursor) {
    permissions.require(actor, ASSIGN);
    pageSize(limit);
    String binding = "report-handlers:" + actor + ":" + limit + ":";
    var rows = mapper.handlers(edge(cursor, binding), limit + 1);
    boolean more = rows.size() > limit;
    var page = rows.subList(0, Math.min(limit, rows.size()));
    return new Page<>(
        page.stream().map(r -> new Handler(id(r, "id"), (String) r.get("nickname"))).toList(),
        more ? cursor(binding, id(page.getLast(), "id")) : null);
  }

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public Assignment assign(long actor, long id, JsonNode body) {
    permissions.require(actor, ASSIGN);
    if (body == null || !body.isObject() || body.size() != 1 || !body.path("adminId").isString())
      throw ReportRules.invalid();
    long handler = ReportRules.positiveId(body.path("adminId").asText());
    var report = locked(id);
    if (number(report, "status") == CLOSED) throw changed();
    if (!permissions.has(handler, HANDLE)) throw ReportRules.invalid();
    Long old = mapper.assignee(id);
    if (old != null && old == handler)
      return new Assignment(Long.toString(id), Long.toString(handler));
    mapper.assign(id, handler, actor);
    String action = old == null ? "ASSIGN" : "REASSIGN";
    record(id, actor, action, null, null, handler, Map.of("assigneeId", Long.toString(handler)));
    return new Assignment(Long.toString(id), Long.toString(handler));
  }

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public Detail detail(long actor, long id) {
    permissions.require(actor, HANDLE);
    var report = locked(id);
    authorized(actor, id);
    record(id, actor, "READ_EVIDENCE", null, null, null, Map.of());
    var evidence = new ArrayList<Map<String, Object>>();
    for (var row : mapper.evidence(id)) {
      JsonNode snapshot = json.readTree((String) row.get("snapshot"));
      var entry = new LinkedHashMap<String, Object>();
      snapshot.properties().forEach(e -> entry.put(e.getKey(), e.getValue()));
      entry.remove("relativePosition");
      entry.put("position", number(row, "position_no"));
      evidence.add(entry);
    }
    var actions =
        mapper.actions(id).stream()
            .map(
                r ->
                    new Action(
                        (String) r.get("action_code"),
                        id(r, "actor_id"),
                        time(r.get("created_at")),
                        (String) r.get("internal_note"),
                        (String) r.get("public_result"),
                        id(r, "assignee_id")))
            .toList();
    return new Detail(
        Long.toString(id),
        kind(report),
        state(report),
        time(report.get("created_at")),
        (String) report.get("public_result"),
        id(report, "target_id"),
        (String) report.get("reason"),
        evidence,
        actions);
  }

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public Mutation act(long actor, long id, JsonNode body, String keyText) {
    permissions.require(actor, HANDLE);
    var input = parseAction(body);
    if (keyText == null
        || keyText.isBlank()
        || keyText.length() > MAX_KEY
        || !StandardCharsets.US_ASCII.newEncoder().canEncode(keyText)) throw ReportRules.invalid();
    // Always recheck current assignment, including retries after a reassignment.
    var report = locked(id);
    authorized(actor, id);
    byte[] route = ("POST /admin/reports/" + id + "/actions").getBytes(StandardCharsets.US_ASCII);
    byte[] key = keyText.getBytes(StandardCharsets.US_ASCII);
    byte[] digest = digest(json.writeValueAsString(input));
    mapper.reserve(actor, route, key, digest);
    var saved = mapper.replay(actor, route, key).getFirst();
    Object expired = saved.get("expired");
    if (Boolean.TRUE.equals(expired) || expired instanceof Number n && n.intValue() != 0)
      mapper.resetExpired(actor, route, key, digest);
    else {
      if (!MessageDigest.isEqual((byte[]) saved.get("request_digest"), digest))
        throw new ApiError(ApiStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", "该幂等键已用于不同请求");
      if (saved.get("summary") != null)
        return json.readValue((String) saved.get("summary"), Mutation.class);
    }
    boolean start = input.action().equals("START");
    if (number(report, "status") != (start ? PENDING : PROCESSING)) throw changed();
    int next = start ? PROCESSING : CLOSED;
    mapper.transition(id, next, input.result());
    record(
        id,
        actor,
        input.action(),
        input.note(),
        input.result(),
        null,
        Map.of("status", STATES.get(next)));
    notifications.notifyReport(number(report, "reporter_id"), id);
    var result = new Mutation(Long.toString(id), STATES.get(next), input.result());
    mapper.complete(actor, route, key, json.writeValueAsString(result));
    return result;
  }

  private record Input(String action, String note, String result) {}

  private static Input parseAction(JsonNode body) {
    if (body == null || !body.isObject() || !body.path("action").isString())
      throw ReportRules.invalid();
    for (var e : body.properties())
      if (!Set.of("action", "internalNote", "publicResult").contains(e.getKey()))
        throw ReportRules.invalid();
    String action = body.path("action").asText();
    if (!Set.of("START", "CLOSE").contains(action)) throw ReportRules.invalid();
    String note = text(body, "internalNote", false);
    String result = text(body, "publicResult", action.equals("CLOSE"));
    if (action.equals("START") && result != null) throw ReportRules.invalid();
    return new Input(action, note, result);
  }

  private static String text(JsonNode body, String field, boolean required) {
    if (!body.has(field) || body.path(field).isNull()) {
      if (required) throw ReportRules.invalid();
      return null;
    }
    if (!body.path(field).isString()) throw ReportRules.invalid();
    String value = body.path(field).asText().replaceAll("^[\\s\\p{Z}]+|[\\s\\p{Z}]+$", "");
    if (value.codePointCount(0, value.length()) > MAX_TEXT || required && value.isEmpty())
      throw ReportRules.invalid();
    return value.isEmpty() ? null : value;
  }

  private Map<String, Object> locked(long id) {
    var rows = mapper.lock(id);
    if (rows.isEmpty()) throw missing();
    return rows.getFirst();
  }

  private void authorized(long actor, long id) {
    Long handler = mapper.assignee(id);
    if (handler == null || handler != actor) throw missing();
  }

  private void record(
      long id,
      long actor,
      String action,
      String note,
      String result,
      Long handler,
      Map<String, Object> summary) {
    mapper.action(id, actor, action, note, result, handler);
    mapper.audit(id, actor, action, json.writeValueAsString(summary));
  }

  private static void pageSize(int limit) {
    if (limit < 1 || limit > MAX_PAGE) throw ReportRules.invalid();
  }

  private static Long edge(String token, String binding) {
    if (token == null) return null;
    try {
      String decoded = new String(Base64.getUrlDecoder().decode(token), StandardCharsets.UTF_8);
      if (!decoded.startsWith(binding)) throw ReportRules.invalid();
      return ReportRules.positiveId(decoded.substring(binding.length()));
    } catch (IllegalArgumentException error) {
      throw ReportRules.invalid();
    }
  }

  private static String cursor(String binding, String id) {
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString((binding + id).getBytes(StandardCharsets.UTF_8));
  }

  private static long number(Map<String, Object> row, String field) {
    return ((Number) row.get(field)).longValue();
  }

  private static String id(Map<String, Object> row, String field) {
    return row.get(field) == null ? null : row.get(field).toString();
  }

  private static String kind(Map<String, Object> row) {
    return KINDS.get((int) number(row, "target_kind"));
  }

  private static String state(Map<String, Object> row) {
    return STATES.get((int) number(row, "status"));
  }

  private static String time(Object value) {
    return value instanceof Timestamp t
        ? t.toInstant().toString()
        : ((LocalDateTime) value).toInstant(ZoneOffset.UTC).toString();
  }

  private static ApiError missing() {
    return new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "案件不存在或未授权");
  }

  private static ApiError changed() {
    return new ApiError(ApiStatus.CONFLICT, "STATE_CHANGED", "案件状态已变化");
  }

  private static byte[] digest(String value) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException error) {
      throw new IllegalStateException(error);
    }
  }
}
