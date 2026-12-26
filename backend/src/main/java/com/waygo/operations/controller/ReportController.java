package com.waygo.operations.controller;

import com.waygo.operations.dto.ReportPage;
import com.waygo.operations.dto.ReportResponse;
import com.waygo.operations.service.ReportService;
import com.waygo.platform.security.SecurityContext;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1")
public class ReportController {
  private final ReportService reports;

  public ReportController(ReportService reports) {
    this.reports = reports;
  }

  @PostMapping("/reports")
  @ResponseStatus(HttpStatus.CREATED)
  public ReportResponse create(@RequestBody JsonNode body, HttpServletRequest request) {
    return reports.create(SecurityContext.userId(), body, request);
  }

  @GetMapping("/me/reports")
  public ReportPage list(
      @RequestParam(required = false) String status,
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(required = false) String cursor) {
    return reports.list(SecurityContext.userId(), status, limit, cursor);
  }

  @GetMapping("/me/reports/{id}")
  public ReportResponse detail(@PathVariable long id) {
    return reports.detail(SecurityContext.userId(), id);
  }
}
