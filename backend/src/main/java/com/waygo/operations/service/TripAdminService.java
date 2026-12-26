package com.waygo.operations.service;

import com.waygo.trip.dto.response.TripMutationResponse;
import tools.jackson.databind.JsonNode;

public interface TripAdminService {
  com.waygo.operations.dto.AdminTripResponse.Page list(
      long actor, String tripId, String ownerId, String status, int limit, String cursor);

  TripMutationResponse cancel(long actor, long tripId, JsonNode body, String key);
}
