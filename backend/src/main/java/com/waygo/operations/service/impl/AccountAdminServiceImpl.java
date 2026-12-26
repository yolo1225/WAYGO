package com.waygo.operations.service.impl;

import com.waygo.identity.service.AccountModerationService;
import com.waygo.identity.service.PermissionService;
import com.waygo.operations.domain.ModerationRules;
import com.waygo.operations.domain.ReportRules;
import com.waygo.operations.dto.AdminAccountResponse.*;
import com.waygo.operations.mapper.AccountAdminMapper;
import com.waygo.operations.service.AccountAdminService;
import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class AccountAdminServiceImpl implements AccountAdminService {
  private static final int MAX_PAGE = 100;
  private static final int MAX_KEY = 128;
  private static final int ACTIVE = 1;
  private static final int DISABLED = 2;
  private final AccountAdminMapper mapper;
  private final AccountModerationService accounts;
  private final PermissionService permissions;
  private final ObjectMapper json;

  public AccountAdminServiceImpl(
      AccountAdminMapper mapper,
      AccountModerationService accounts,
      PermissionService permissions,
      ObjectMapper json) {
    this.mapper = mapper;
    this.accounts = accounts;
    this.permissions = permissions;
    this.json = json;
  }

  @Override
  public Page list(long actor, String userId, String status, int limit, String cursor) {
    permissions.require(actor, "USER_MANAGE");
    if (limit < 1 || limit > MAX_PAGE) throw ReportRules.invalid();
    Long target = userId == null ? null : ReportRules.positiveId(userId);
    Integer state =
        status == null || status.isEmpty()
            ? null
            : switch (status) {
              case "ACTIVE" -> ACTIVE;
              case "DISABLED" -> DISABLED;
              default -> throw ReportRules.invalid();
            };
    String binding = "admin-users:" + actor + ":" + target + ":" + state + ":" + limit + ":";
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
    var rows = mapper.list(target, state, before, limit + 1);
    boolean more = rows.size() > limit;
    var page = rows.subList(0, Math.min(limit, rows.size()));
    String next =
        more
            ? Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(
                    (binding + page.getLast().get("id")).getBytes(StandardCharsets.UTF_8))
            : null;
    return new Page(
        page.stream()
            .map(
                row ->
                    new Item(
                        row.get("id").toString(),
                        (String) row.get("nickname"),
                        ((Number) row.get("status")).intValue() == ACTIVE ? "ACTIVE" : "DISABLED",
                        row.get("email_verified_at") != null))
            .toList(),
        next);
  }

  @Override
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public Mutation setStatus(long actor, long target, JsonNode body, String keyText) {
    permissions.require(actor, "USER_MANAGE");
    var input = ModerationRules.account(body);
    if (keyText == null
        || keyText.isBlank()
        || keyText.length() > MAX_KEY
        || !StandardCharsets.US_ASCII.newEncoder().canEncode(keyText)) throw ReportRules.invalid();
    byte[] route = ("PUT /admin/users/" + target + "/status").getBytes(StandardCharsets.US_ASCII);
    byte[] key = keyText.getBytes(StandardCharsets.US_ASCII);
    byte[] digest = digest(json.writeValueAsString(input));
    // Guard before idempotency insert: its account FK takes a shared record lock.
    // Opposite-target disables must not each hold an actor FK lock before the guard.
    accounts.lockChanges(actor);
    mapper.reserve(actor, route, key, digest);
    var previous = mapper.replay(actor, route, key).getFirst();
    Object expired = previous.get("expired");
    if (Boolean.TRUE.equals(expired) || expired instanceof Number n && n.intValue() != 0)
      mapper.resetExpired(actor, route, key, digest);
    else {
      if (!MessageDigest.isEqual((byte[]) previous.get("request_digest"), digest))
        throw new ApiError(ApiStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", "该幂等键已用于不同请求");
      if (previous.get("summary") != null)
        return json.readValue((String) previous.get("summary"), Mutation.class);
    }
    boolean changed = accounts.setStatus(actor, target, input.state());
    var result = new Mutation(Long.toString(target), input.status());
    if (changed)
      mapper.audit(
          actor, target, input.reason(), json.writeValueAsString(Map.of("status", input.status())));
    mapper.complete(actor, route, key, json.writeValueAsString(result));
    return result;
  }

  private static byte[] digest(String value) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException error) {
      throw new IllegalStateException(error);
    }
  }
}
