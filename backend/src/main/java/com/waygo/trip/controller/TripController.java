package com.waygo.trip.controller;

import com.waygo.platform.security.SecurityContext;
import com.waygo.trip.dto.request.CreateApplicationRequest;
import com.waygo.trip.dto.response.ApplicationListResponse;
import com.waygo.trip.dto.response.ApplicationResponse;
import com.waygo.trip.dto.response.MyTripsResponse;
import com.waygo.trip.dto.response.ParticipationLeaveResponse;
import com.waygo.trip.dto.response.TripDetailResponse;
import com.waygo.trip.dto.response.TripDraftListResponse;
import com.waygo.trip.dto.response.TripDraftResponse;
import com.waygo.trip.dto.response.TripListResponse;
import com.waygo.trip.dto.response.TripMemberListResponse;
import com.waygo.trip.dto.response.TripMutationResponse;
import com.waygo.trip.service.ApplicationService;
import com.waygo.trip.service.TripService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1")
public class TripController {
  private final TripService trips;
  private final ApplicationService applications;

  public TripController(TripService trips, ApplicationService applications) {
    this.trips = trips;
    this.applications = applications;
  }

  @PostMapping("/trip-drafts")
  public ResponseEntity<TripDraftResponse> createDraft(@RequestBody JsonNode request) {
    return ResponseEntity.status(HttpStatus.CREATED).body(trips.createDraft(request.get("fields")));
  }

  @GetMapping("/places")
  public com.waygo.trip.dto.response.PlaceCatalogResponse places(HttpServletRequest request) {
    return trips.listPlaces(request);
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

  @GetMapping("/trips/{id}/members")
  public TripMemberListResponse members(@PathVariable String id, HttpServletRequest request) {
    return trips.listMembers(id, request);
  }

  @GetMapping("/me/trips")
  public MyTripsResponse myTrips(HttpServletRequest request) {
    return trips.listMyTrips(request);
  }

  @PatchMapping("/trips/{id}")
  public TripMutationResponse updateTrip(
      @PathVariable String id, @RequestBody JsonNode request, HttpServletRequest httpRequest) {
    return trips.updateTrip(id, request, httpRequest);
  }

  @PostMapping("/trips/{id}/pause")
  public TripMutationResponse pauseTrip(@PathVariable String id, HttpServletRequest request) {
    return trips.pauseTrip(id, request);
  }

  @PostMapping("/trips/{id}/resume")
  public TripMutationResponse resumeTrip(@PathVariable String id, HttpServletRequest request) {
    return trips.resumeTrip(id, request);
  }

  @PostMapping("/trips/{id}/cancel")
  public TripMutationResponse cancelTrip(
      @PathVariable String id, @RequestBody JsonNode body, HttpServletRequest request) {
    return trips.cancelTrip(id, body, request);
  }

  @PostMapping("/trips/{id}/applications")
  public ResponseEntity<ApplicationResponse> apply(
      @PathVariable String id,
      @RequestBody(required = false) CreateApplicationRequest body,
      HttpServletRequest request) {
    return ResponseEntity.status(HttpStatus.CREATED).body(applications.apply(id, body, request));
  }

  @GetMapping("/trips/{id}/applications")
  public ApplicationListResponse tripApplications(
      @PathVariable String id, HttpServletRequest request) {
    return applications.listForTrip(id, request);
  }

  @GetMapping("/me/applications")
  public ApplicationListResponse myApplications(HttpServletRequest request) {
    return applications.listMine(request);
  }

  @PostMapping("/applications/{id}/accept")
  public ApplicationResponse accept(@PathVariable String id, HttpServletRequest request) {
    return applications.accept(id, request);
  }

  @PostMapping("/applications/{id}/reject")
  public ApplicationResponse reject(@PathVariable String id, HttpServletRequest request) {
    return applications.reject(id, request);
  }

  @PostMapping("/applications/{id}/withdraw")
  public ApplicationResponse withdraw(@PathVariable String id, HttpServletRequest request) {
    return applications.withdraw(id, request);
  }

  @PostMapping("/participations/{id}/leave")
  public ParticipationLeaveResponse leave(
      @PathVariable String id, @RequestBody JsonNode body, HttpServletRequest request) {
    return applications.leave(id, body != null && body.path("confirmed").asBoolean(false), request);
  }

  @GetMapping("/notifications")
  public Map<String, Object> notifications(HttpServletRequest request) {
    return trips.notifications(SecurityContext.userId(), request);
  }

  @PutMapping("/notifications/{id}/read")
  public Map<String, Object> markNotificationRead(@PathVariable String id) {
    return trips.markNotificationRead(id, SecurityContext.userId());
  }

  @PutMapping("/notifications/read")
  public Map<String, Object> markNotificationsRead(@RequestBody JsonNode request) {
    return trips.markNotificationsRead(request, SecurityContext.userId());
  }
}
