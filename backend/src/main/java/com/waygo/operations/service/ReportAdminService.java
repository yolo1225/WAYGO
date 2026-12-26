package com.waygo.operations.service;

import com.waygo.operations.dto.AdminReportResponse.*;
import tools.jackson.databind.JsonNode;

public interface ReportAdminService {
  Page<Summary> queue(
      long actor, String status, String assignee, String unassigned, int limit, String cursor);

  Page<Handler> handlers(long actor, int limit, String cursor);

  Assignment assign(long actor, long id, JsonNode body);

  Detail detail(long actor, long id);

  Mutation act(long actor, long id, JsonNode body, String key);
}
