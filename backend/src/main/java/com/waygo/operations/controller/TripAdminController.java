package com.waygo.operations.controller;

import com.waygo.operations.service.TripAdminService;
import com.waygo.platform.security.SecurityContext;
import com.waygo.trip.dto.response.TripMutationResponse;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/admin/trips")
public class TripAdminController {
  private final TripAdminService trips;

  public TripAdminController(TripAdminService trips) {
    this.trips = trips;
  }

  @PostMapping("/{id}/cancel")
  public TripMutationResponse cancel(
      @PathVariable long id,
      @RequestBody JsonNode body,
      @RequestHeader(value = "Idempotency-Key", required = false) String key) {
    return trips.cancel(SecurityContext.userId(), id, body, key);
  }

  @GetMapping
  public com.waygo.operations.dto.AdminTripResponse.Page list(
      @RequestParam(required = false) String tripId,
      @RequestParam(required = false) String ownerId,
      @RequestParam(required = false) String status,
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(required = false) String cursor) {
    return trips.list(SecurityContext.userId(), tripId, ownerId, status, limit, cursor);
  }
}
