package com.waygo.operations.controller;

import com.waygo.operations.dto.PlaceResponse;
import com.waygo.operations.service.PlaceAdminService;
import com.waygo.platform.security.SecurityContext;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/admin/places")
public class PlaceAdminController {
  private final PlaceAdminService places;

  public PlaceAdminController(PlaceAdminService places) {
    this.places = places;
  }

  @GetMapping
  public PlaceResponse.Page list(
      @RequestParam(required = false) String q,
      @RequestParam(required = false) String enabled,
      @RequestParam(defaultValue = "20") int limit,
      @RequestParam(required = false) String cursor) {
    return places.list(SecurityContext.userId(), q, enabled, limit, cursor);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public PlaceResponse create(
      @RequestBody JsonNode body,
      @RequestHeader(value = "Idempotency-Key", required = false) String key) {
    return places.save(SecurityContext.userId(), null, body, key);
  }

  @PatchMapping("/{id}")
  public PlaceResponse update(
      @PathVariable long id,
      @RequestBody JsonNode body,
      @RequestHeader(value = "Idempotency-Key", required = false) String key) {
    return places.save(SecurityContext.userId(), id, body, key);
  }
}
