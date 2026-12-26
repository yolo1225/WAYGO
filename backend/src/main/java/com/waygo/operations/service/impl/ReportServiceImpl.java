package com.waygo.operations.service.impl;

import com.waygo.chat.service.MessageReportService;
import com.waygo.identity.service.AuthService;
import com.waygo.operations.domain.ReportRules;
import com.waygo.operations.dto.ReportPage;
import com.waygo.operations.dto.ReportResponse;
import com.waygo.operations.mapper.ReportMapper;
import com.waygo.operations.service.ReportService;
import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import com.waygo.trip.service.TripService;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class ReportServiceImpl implements ReportService {
  private static final int MAX_KEY_BYTES = 128;
  private static final int MAX_PAGE_SIZE = 100;
  private static final Map<Integer, String> KINDS =
      Map.of(1, "USER", 2, "TRIP", 3, "MESSAGE", 4, "FEEDBACK");
  private static final Map<Integer, String> STATES =
      Map.of(1, "PENDING", 2, "PROCESSING", 3, "CLOSED");
  private final ReportMapper mapper;
  private final AuthService accounts;
  private final TripService trips;
  private final MessageReportService messages;
  private final ObjectMapper json;
  private final Clock clock;

  public ReportServiceImpl(
      ReportMapper mapper,
      AuthService accounts,
      TripService trips,
      MessageReportService messages,
      ObjectMapper json,
      Clock clock) {
    this.mapper = mapper;
    this.accounts = accounts;
    this.trips = trips;
    this.messages = messages;
    this.json = json;
    this.clock = clock;
  }

  private record Evidence(int position, long source, Object snapshot) {}

  @Override
  @Transactional(isolation = Isolation.REPEATABLE_READ)
  public ReportResponse create(long actor, JsonNode body, HttpServletRequest request) {
    var input = ReportRules.parse(body);
    String header = request.getHeader("Idempotency-Key");
    if (header == null
        || header.isBlank()
        || header.length() > MAX_KEY_BYTES
        || !StandardCharsets.US_ASCII.newEncoder().canEncode(header)) throw ReportRules.invalid();
    byte[] key = header.getBytes(StandardCharsets.US_ASCII);
    byte[] digest = digest(json.writeValueAsString(input));
    mapper.reserve(actor, key, digest);
    var stored = mapper.idempotency(actor, key).getFirst();
    if (Boolean.TRUE.equals(stored.get("expired"))
        || stored.get("expired") instanceof Number value && value.intValue() != 0) {
      mapper.resetExpired(actor, key, digest);
    } else {
      if (!MessageDigest.isEqual((byte[]) stored.get("request_digest"), digest))
        throw new ApiError(ApiStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", "该幂等键已用于不同请求");
      if (stored.get("summary") != null)
        return json.readValue((String) stored.get("summary"), ReportResponse.class);
    }
    List<Evidence> evidence = collect(actor, input, request);
    Timestamp now =
        Timestamp.from(clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
    var fields = new LinkedHashMap<String, Object>();
    fields.put("actor", actor);
    fields.put("kind", input.kindCode());
    fields.put("target", input.targetId());
    fields.put("reason", input.reason());
    fields.put("now", now);
    mapper.insert(fields);
    long report = ((Number) fields.get("id")).longValue();
    for (var entry : evidence)
      mapper.evidence(
          report, entry.position(), entry.source(), json.writeValueAsString(entry.snapshot()));
    if (input.targetKind().equals("TRIP")) mapper.tripFact(input.targetId(), now);
    var response =
        new ReportResponse(
            Long.toString(report), input.targetKind(), "PENDING", now.toInstant().toString(), null);
    mapper.complete(actor, key, json.writeValueAsString(response));
    return response;
  }

  private List<Evidence> collect(long actor, ReportRules.Input input, HttpServletRequest request) {
    if (input.targetKind().equals("FEEDBACK")) return List.of();
    long target = input.targetId();
    if (input.targetKind().equals("USER")) {
      if (target == actor) throw ReportRules.invalid();
      var profile = accounts.publicProfile(request, Long.toString(target));
      var snapshot = new LinkedHashMap<String, Object>();
      snapshot.put("userId", profile.userId());
      snapshot.put("nickname", profile.nickname());
      return List.of(new Evidence(0, target, snapshot));
    }
    if (input.targetKind().equals("TRIP")) {
      var trip = trips.getTrip(Long.toString(target));
      if (trip.owner().userId().equals(Long.toString(actor))) throw ReportRules.invalid();
      return List.of(
          new Evidence(
              0,
              target,
              Map.of(
                  "tripId",
                  trip.tripId(),
                  "origin",
                  trip.origin().text(),
                  "destination",
                  trip.destination().text(),
                  "departureStart",
                  trip.departureStart(),
                  "departureEnd",
                  trip.departureEnd(),
                  "status",
                  trip.status())));
    }
    var result = new ArrayList<Evidence>();
    for (var text : messages.evidence(actor, target))
      result.add(new Evidence(text.relativePosition(), Long.parseLong(text.messageId()), text));
    return result;
  }

  @Override
  public ReportPage list(long actor, String status, int limit, String cursor) {
    if (limit < 1 || limit > MAX_PAGE_SIZE) throw ReportRules.invalid();
    Integer code = null;
    if (status != null && !status.isEmpty())
      code =
          STATES.entrySet().stream()
              .filter(entry -> entry.getValue().equals(status))
              .map(Map.Entry::getKey)
              .findFirst()
              .orElseThrow(ReportRules::invalid);
    String binding = "reports:" + actor + ":" + code + ":" + limit + ":";
    Long before = null;
    if (cursor != null) {
      try {
        String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        if (!decoded.startsWith(binding)) throw ReportRules.invalid();
        before = ReportRules.positiveId(decoded.substring(binding.length()));
      } catch (IllegalArgumentException error) {
        throw ReportRules.invalid();
      }
    }
    var rows = mapper.list(actor, code, before, limit + 1);
    boolean more = rows.size() > limit;
    var page = rows.subList(0, Math.min(limit, rows.size()));
    String next =
        more
            ? Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(
                    (binding + page.getLast().get("id")).getBytes(StandardCharsets.UTF_8))
            : null;
    return new ReportPage(page.stream().map(ReportServiceImpl::project).toList(), next);
  }

  @Override
  public ReportResponse detail(long actor, long reportId) {
    var rows = mapper.detail(actor, reportId);
    if (rows.isEmpty()) throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "案件不存在");
    return project(rows.getFirst());
  }

  private static ReportResponse project(Map<String, Object> row) {
    Object date = row.get("created_at");
    String time =
        date instanceof Timestamp stamp
            ? stamp.toInstant().toString()
            : ((LocalDateTime) date).toInstant(ZoneOffset.UTC).toString();
    return new ReportResponse(
        String.valueOf(row.get("id")),
        KINDS.get(((Number) row.get("target_kind")).intValue()),
        STATES.get(((Number) row.get("status")).intValue()),
        time,
        (String) row.get("public_result"));
  }

  private static byte[] digest(String text) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException error) {
      throw new IllegalStateException(error);
    }
  }
}
