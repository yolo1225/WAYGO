package com.waygo.operations.controller;

import com.waygo.operations.dto.PilotStatisticsResponse;
import com.waygo.operations.service.PilotStatisticsService;
import com.waygo.platform.security.SecurityContext;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/statistics")
public class PilotStatisticsController {
  private final PilotStatisticsService statistics;

  public PilotStatisticsController(PilotStatisticsService statistics) {
    this.statistics = statistics;
  }

  @GetMapping
  public ResponseEntity<PilotStatisticsResponse> query(
      @RequestParam(required = false) String fromDate,
      @RequestParam(required = false) String toDate) {
    var snapshot = statistics.query(SecurityContext.userId(), fromDate, toDate);
    return ResponseEntity.ok()
        .header("X-Statistics-As-Of", snapshot.asOf().toString())
        .header("X-Report-Fact-Coverage-Start", snapshot.coverageStart())
        .body(snapshot.statistics());
  }
}
