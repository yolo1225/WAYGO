package com.waygo.operations.service;

import com.waygo.operations.dto.PilotStatisticsResponse;
import java.time.Instant;

public interface PilotStatisticsService {
  record Snapshot(PilotStatisticsResponse statistics, Instant asOf, String coverageStart) {}

  Snapshot query(long actor, String from, String to);
}
