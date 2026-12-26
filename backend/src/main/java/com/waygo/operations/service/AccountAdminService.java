package com.waygo.operations.service;

import com.waygo.operations.dto.AdminAccountResponse.*;
import tools.jackson.databind.JsonNode;

public interface AccountAdminService {
  Page list(long actor, String userId, String status, int limit, String cursor);

  Mutation setStatus(long actor, long target, JsonNode body, String key);
}
