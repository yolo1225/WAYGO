package com.waygo.operations.service.impl;

import com.waygo.identity.service.PermissionService;
import com.waygo.operations.domain.PlaceRules;
import com.waygo.operations.domain.ReportRules;
import com.waygo.operations.dto.PlaceResponse;
import com.waygo.operations.mapper.AccountAdminMapper;
import com.waygo.operations.mapper.PlaceAdminMapper;
import com.waygo.operations.service.PlaceAdminService;
import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class PlaceAdminServiceImpl implements PlaceAdminService {
  private static final int CREATED = 201;
  private static final int OK = 200;
  private static final int MAX_PAGE = 100;
  private static final int MAX_KEY = 128;
  private final PlaceAdminMapper mapper;
  private final AccountAdminMapper keys;
  private final PermissionService permissions;
  private final ObjectMapper json;

  public PlaceAdminServiceImpl(
      PlaceAdminMapper mapper,
      AccountAdminMapper keys,
      PermissionService permissions,
      ObjectMapper json) {
    this.mapper = mapper;
    this.keys = keys;
    this.permissions = permissions;
    this.json = json;
  }

  @Override
  public PlaceResponse.Page list(long actor, String q, String enabled, int limit, String cursor) {
    permissions.require(actor, "PLACE_MANAGE");
    if (limit < 1 || limit > MAX_PAGE) throw ReportRules.invalid();
    String query = q == null || q.isBlank() ? null : PlaceRules.search(q);
    Boolean state =
        enabled == null
            ? null
            : switch (enabled) {
              case "true" -> true;
              case "false" -> false;
              default -> throw ReportRules.invalid();
            };
    String binding =
        "places:"
            + actor
            + ":"
            + json.writeValueAsString(java.util.Arrays.asList(query, state, limit))
            + ":";
    Long before = null;
    if (cursor != null) {
      try {
        String value = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        if (!value.startsWith(binding)) throw ReportRules.invalid();
        before = ReportRules.positiveId(value.substring(binding.length()));
      } catch (IllegalArgumentException error) {
        throw ReportRules.invalid();
      }
    }
    var rows = mapper.list(query, state, before, limit + 1);
    boolean more = rows.size() > limit;
    var page = rows.subList(0, Math.min(rows.size(), limit));
    String next =
        more
            ? Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(
                    (binding + page.getLast().get("id")).getBytes(StandardCharsets.UTF_8))
            : null;
    return new PlaceResponse.Page(
        page.stream().map(PlaceAdminServiceImpl::response).toList(), next);
  }

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public PlaceResponse save(long actor, Long id, JsonNode body, String keyText) {
    permissions.require(actor, "PLACE_MANAGE");
    if (id != null && id < 1 || body == null || !body.isObject() || body.isEmpty())
      throw ReportRules.invalid();
    for (var field : body.properties())
      if (!Set.of("name", "enabled").contains(field.getKey())) throw ReportRules.invalid();
    if (id == null && (!body.has("name") || body.has("enabled"))) throw ReportRules.invalid();
    String name = null;
    if (body.has("name")) {
      if (!body.path("name").isString()) throw ReportRules.invalid();
      name = PlaceRules.name(body.path("name").asText());
    }
    if (body.has("enabled") && !body.path("enabled").isBoolean()) throw ReportRules.invalid();
    if (keyText == null
        || keyText.isBlank()
        || keyText.length() > MAX_KEY
        || !StandardCharsets.US_ASCII.newEncoder().canEncode(keyText)) throw ReportRules.invalid();
    byte[]
        route =
            ((id == null ? "POST /admin/places" : "PATCH /admin/places/" + id))
                .getBytes(StandardCharsets.US_ASCII),
        key = keyText.getBytes(StandardCharsets.US_ASCII);
    byte[] digest = digest(json.writeValueAsString(body));
    keys.reserve(actor, route, key, digest);
    var saved = keys.replay(actor, route, key).getFirst();
    if (truth(saved.get("expired"))) keys.resetExpired(actor, route, key, digest);
    else {
      if (!MessageDigest.isEqual((byte[]) saved.get("request_digest"), digest))
        throw new ApiError(ApiStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", "该幂等键已用于不同请求");
      if (saved.get("summary") != null)
        return json.readValue((String) saved.get("summary"), PlaceResponse.class);
    }
    boolean creating = id == null;
    PlaceResponse result;
    try {
      if (id == null) {
        mapper.create(name, PlaceRules.search(name));
        id = mapper.lastId();
        result = new PlaceResponse(id.toString(), name, true);
        mapper.audit(actor, id, json.writeValueAsString(result));
      } else {
        var rows = mapper.lock(id);
        if (rows.isEmpty()) throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "地点不存在");
        var previous = response(rows.getFirst());
        String nextName = name == null ? previous.name() : name;
        boolean enabled =
            body.has("enabled") ? body.path("enabled").asBoolean() : previous.enabled();
        result = new PlaceResponse(id.toString(), nextName, enabled);
        if (!result.equals(previous)) {
          mapper.update(id, nextName, PlaceRules.search(nextName), enabled);
          mapper.audit(
              actor, id, json.writeValueAsString(Map.of("before", previous, "after", result)));
        }
      }
    } catch (DuplicateKeyException error) {
      throw new ApiError(ApiStatus.CONFLICT, "STATE_CHANGED", "地点名称已存在");
    }
    mapper.complete(actor, route, key, creating ? CREATED : OK, json.writeValueAsString(result));
    return result;
  }

  private static PlaceResponse response(Map<String, Object> row) {
    return new PlaceResponse(
        row.get("id").toString(), (String) row.get("name"), truth(row.get("enabled")));
  }

  private static boolean truth(Object value) {
    return Boolean.TRUE.equals(value) || value instanceof Number n && n.intValue() != 0;
  }

  private static byte[] digest(String value) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
    } catch (java.security.NoSuchAlgorithmException error) {
      throw new IllegalStateException(error);
    }
  }
}
