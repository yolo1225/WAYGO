package com.waygo.operations.service.impl;

import com.waygo.identity.service.PermissionService;
import com.waygo.operations.domain.ModerationRules;
import com.waygo.operations.domain.ReportRules;
import com.waygo.operations.mapper.AccountAdminMapper;
import com.waygo.operations.service.TripAdminService;
import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import com.waygo.trip.dto.response.TripMutationResponse;
import com.waygo.trip.service.TripService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class TripAdminServiceImpl implements TripAdminService {
  private static final int MAX_KEY = 128;
  private static final int MAX_PAGE = 100;
  private final AccountAdminMapper mapper;
  private final PermissionService permissions;
  private final TripService trips;
  private final ObjectMapper json;
  private final Clock clock;

  public TripAdminServiceImpl(
      AccountAdminMapper mapper,
      PermissionService permissions,
      TripService trips,
      ObjectMapper json,
      Clock clock) {
    this.mapper = mapper;
    this.permissions = permissions;
    this.trips = trips;
    this.json = json;
    this.clock = clock;
  }

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public TripMutationResponse cancel(long actor, long tripId, JsonNode body, String keyText) {
    permissions.require(actor, "TRIP_MANAGE");
    var input = ModerationRules.cancellation(body);
    if (keyText == null
        || keyText.isBlank()
        || keyText.length() > MAX_KEY
        || !StandardCharsets.US_ASCII.newEncoder().canEncode(keyText)) throw ReportRules.invalid();
    byte[] route = ("POST /admin/trips/" + tripId + "/cancel").getBytes(StandardCharsets.US_ASCII);
    byte[] key = keyText.getBytes(StandardCharsets.US_ASCII),
        digest = digest(json.writeValueAsString(input));
    mapper.reserve(actor, route, key, digest);
    var saved = mapper.replay(actor, route, key).getFirst();
    Object expired = saved.get("expired");
    if (Boolean.TRUE.equals(expired) || expired instanceof Number n && n.intValue() != 0)
      mapper.resetExpired(actor, route, key, digest);
    else {
      if (!MessageDigest.isEqual((byte[]) saved.get("request_digest"), digest))
        throw new ApiError(ApiStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", "该幂等键已用于不同请求");
      if (saved.get("summary") != null)
        return json.readValue((String) saved.get("summary"), TripMutationResponse.class);
    }
    var result = trips.cancelByAdministrator(tripId, clock.instant());
    mapper.tripAudit(actor, tripId, input.reason());
    mapper.complete(actor, route, key, json.writeValueAsString(result));
    return result;
  }

  @Override
  public com.waygo.operations.dto.AdminTripResponse.Page list(
      long actor, String tripId, String ownerId, String status, int limit, String cursor) {
    permissions.require(actor, "TRIP_MANAGE");
    if (limit < 1 || limit > MAX_PAGE) throw ReportRules.invalid();
    Long id = tripId == null ? null : ReportRules.positiveId(tripId),
        owner = ownerId == null ? null : ReportRules.positiveId(ownerId);
    String state = status == null || status.isEmpty() ? null : status;
    if (state != null && !java.util.Set.of("ACTIVE", "CANCELLED", "EXPIRED").contains(state))
      throw ReportRules.invalid();
    String binding =
        "admin-trips:" + actor + ":" + id + ":" + owner + ":" + state + ":" + limit + ":";
    Long before = null;
    if (cursor != null) {
      try {
        String decoded =
            new String(java.util.Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        if (!decoded.startsWith(binding)) throw ReportRules.invalid();
        before = ReportRules.positiveId(decoded.substring(binding.length()));
      } catch (IllegalArgumentException error) {
        throw ReportRules.invalid();
      }
    }
    var rows =
        mapper.trips(id, owner, state, java.sql.Timestamp.from(clock.instant()), before, limit + 1);
    boolean more = rows.size() > limit;
    var page = rows.subList(0, Math.min(limit, rows.size()));
    String next =
        more
            ? java.util.Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(
                    (binding + page.getLast().get("id")).getBytes(StandardCharsets.UTF_8))
            : null;
    return new com.waygo.operations.dto.AdminTripResponse.Page(
        page.stream()
            .map(
                row -> {
                  int capacity = ((Number) row.get("capacity")).intValue(),
                      confirmed = ((Number) row.get("confirmed")).intValue();
                  return new com.waygo.operations.dto.AdminTripResponse.Item(
                      row.get("id").toString(),
                      row.get("version").toString(),
                      (String) row.get("public_status"),
                      Boolean.TRUE.equals(row.get("paused"))
                          || row.get("paused") instanceof Number n && n.intValue() != 0,
                      capacity,
                      confirmed,
                      Math.max(0, capacity - confirmed),
                      row.get("owner_id").toString(),
                      (String) row.get("origin_text"),
                      (String) row.get("destination_text"));
                })
            .toList(),
        next);
  }

  private static byte[] digest(String value) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException error) {
      throw new IllegalStateException(error);
    }
  }
}
