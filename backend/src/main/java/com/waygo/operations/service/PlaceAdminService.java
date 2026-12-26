package com.waygo.operations.service;

import com.waygo.operations.dto.PlaceResponse;
import tools.jackson.databind.JsonNode;

public interface PlaceAdminService {
  PlaceResponse.Page list(long actor, String q, String enabled, int limit, String cursor);

  PlaceResponse save(long actor, Long id, JsonNode body, String key);
}
