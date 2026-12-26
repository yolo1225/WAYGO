package com.waygo.trip.service;

import com.waygo.trip.dto.response.MyTripsResponse;
import com.waygo.trip.dto.response.TripDetailResponse;
import com.waygo.trip.dto.response.TripDraftListResponse;
import com.waygo.trip.dto.response.TripDraftResponse;
import com.waygo.trip.dto.response.TripListResponse;
import com.waygo.trip.dto.response.TripMemberListResponse;
import com.waygo.trip.dto.response.TripMutationResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import tools.jackson.databind.JsonNode;

public interface TripService {
  com.waygo.trip.dto.response.PlaceCatalogResponse listPlaces(HttpServletRequest request);

  TripMutationResponse cancelByAdministrator(long tripId, java.time.Instant now);

  Map<String, Object> notifications(long userId, HttpServletRequest request);

  Map<String, Object> markNotificationRead(String id, long userId);

  Map<String, Object> markNotificationsRead(JsonNode request, long userId);

  TripDraftResponse createDraft(JsonNode fields);

  TripDraftListResponse listDrafts(HttpServletRequest request);

  TripDraftResponse getDraft(String id);

  TripDraftResponse updateDraft(String id, JsonNode request);

  void deleteDraft(String id);

  TripMutationResponse publishDraft(String id, JsonNode request, HttpServletRequest httpRequest);

  TripMutationResponse createTrip(JsonNode fields, HttpServletRequest httpRequest);

  TripListResponse listTrips(HttpServletRequest request);

  TripDetailResponse getTrip(String id);

  TripMemberListResponse listMembers(String id, HttpServletRequest request);

  MyTripsResponse listMyTrips(HttpServletRequest request);

  TripMutationResponse updateTrip(String id, JsonNode request, HttpServletRequest httpRequest);

  TripMutationResponse pauseTrip(String id, HttpServletRequest httpRequest);

  TripMutationResponse resumeTrip(String id, HttpServletRequest httpRequest);

  TripMutationResponse cancelTrip(String id, JsonNode request, HttpServletRequest httpRequest);
}
