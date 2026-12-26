package com.waygo.operations.controller;

import com.waygo.operations.dto.AdminReportResponse.*;
import com.waygo.operations.service.ReportAdminService;
import com.waygo.platform.security.SecurityContext;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/admin")
public class ReportAdminController {
  private final ReportAdminService reports;

  public ReportAdminController(ReportAdminService reports) {
    this.reports = reports;
  }

  @GetMapping("/reports")
  public Page<Summary> queue(
      @RequestParam(required = false) String status,
      @RequestParam(required = false) String assigneeId,
      @RequestParam(required = false) String unassigned,
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(required = false) String cursor) {
    return reports.queue(SecurityContext.userId(), status, assigneeId, unassigned, limit, cursor);
  }

  @GetMapping("/report-handlers")
  public Page<Handler> handlers(
      @RequestParam(defaultValue = "20") int limit, @RequestParam(required = false) String cursor) {
    return reports.handlers(SecurityContext.userId(), limit, cursor);
  }

  @PutMapping("/reports/{id}/assignee")
  public Assignment assign(@PathVariable long id, @RequestBody JsonNode body) {
    return reports.assign(SecurityContext.userId(), id, body);
  }

  @GetMapping("/reports/{id}")
  public Detail detail(@PathVariable long id) {
    return reports.detail(SecurityContext.userId(), id);
  }

  @PostMapping("/reports/{id}/actions")
  public Mutation act(
      @PathVariable long id,
      @RequestBody JsonNode body,
      @RequestHeader(value = "Idempotency-Key", required = false) String key) {
    return reports.act(SecurityContext.userId(), id, body, key);
  }
}
