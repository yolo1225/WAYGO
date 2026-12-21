package com.waygo.trip.controller;

import com.waygo.trip.dto.response.MyTripsResponse;
import com.waygo.trip.dto.response.TripDetailResponse;
import com.waygo.trip.dto.response.TripDraftListResponse;
import com.waygo.trip.dto.response.TripDraftResponse;
import com.waygo.trip.dto.response.TripListResponse;
import com.waygo.trip.dto.response.TripMutationResponse;
import com.waygo.trip.service.TripService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1")
public class TripController {
  private final TripService trips;

  public TripController(TripService trips) {
    this.trips = trips;
  }

  @PostMapping("/trip-drafts")
  public ResponseEntity<TripDraftResponse> createDraft(@RequestBody JsonNode request) {
    return ResponseEntity.status(HttpStatus.CREATED).body(trips.createDraft(request.get("fields")));
  }

  @GetMapping("/trip-drafts")
  public TripDraftListResponse drafts(HttpServletRequest request) {
    return trips.listDrafts(request);
  }

  @GetMapping("/trip-drafts/{id}")
  public TripDraftResponse draft(@PathVariable String id) {
    return trips.getDraft(id);
  }

  @PatchMapping("/trip-drafts/{id}")
  public TripDraftResponse updateDraft(@PathVariable String id, @RequestBody JsonNode request) {
    return trips.updateDraft(id, request);
  }

  @DeleteMapping("/trip-drafts/{id}")
  public ResponseEntity<Void> deleteDraft(@PathVariable String id) {
    trips.deleteDraft(id);
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/trip-drafts/{id}/publish")
  public ResponseEntity<TripMutationResponse> publishDraft(
      @PathVariable String id, @RequestBody JsonNode request, HttpServletRequest httpRequest) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(trips.publishDraft(id, request, httpRequest));
  }

  @PostMapping("/trips")
  public ResponseEntity<TripMutationResponse> createTrip(
      @RequestBody JsonNode request, HttpServletRequest httpRequest) {
    return ResponseEntity.status(HttpStatus.CREATED).body(trips.createTrip(request, httpRequest));
  }

  @GetMapping("/trips")
  public TripListResponse trips(HttpServletRequest request) {
    return trips.listTrips(request);
  }

  @GetMapping("/trips/{id}")
  public TripDetailResponse trip(@PathVariable String id) {
    return trips.getTrip(id);
  }

  @GetMapping("/me/trips")
  public MyTripsResponse myTrips(HttpServletRequest request) {
    return trips.listMyTrips(request);
  }
}
