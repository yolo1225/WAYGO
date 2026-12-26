package com.waygo.operations.controller;

import com.waygo.operations.dto.AdminAccountResponse.*;
import com.waygo.operations.service.AccountAdminService;
import com.waygo.platform.security.SecurityContext;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/admin/users")
public class AccountAdminController {
  private final AccountAdminService accounts;

  public AccountAdminController(AccountAdminService accounts) {
    this.accounts = accounts;
  }

  @GetMapping
  public Page list(
      @RequestParam(required = false) String userId,
      @RequestParam(required = false) String status,
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(required = false) String cursor) {
    return accounts.list(SecurityContext.userId(), userId, status, limit, cursor);
  }

  @PutMapping("/{id}/status")
  public Mutation status(
      @PathVariable long id,
      @RequestBody JsonNode body,
      @RequestHeader(value = "Idempotency-Key", required = false) String key) {
    return accounts.setStatus(SecurityContext.userId(), id, body, key);
  }
}
