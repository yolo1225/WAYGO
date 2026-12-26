package com.waygo.operations.service;

import com.waygo.operations.dto.ReportPage;
import com.waygo.operations.dto.ReportResponse;
import jakarta.servlet.http.HttpServletRequest;
import tools.jackson.databind.JsonNode;

public interface ReportService {
  ReportResponse create(long actor, JsonNode body, HttpServletRequest request);

  ReportPage list(long actor, String status, int limit, String cursor);

  ReportResponse detail(long actor, long reportId);
}
