package com.waygo.trip.service;

import com.waygo.trip.dto.response.MyTripsResponse;
import com.waygo.trip.dto.response.TripDetailResponse;
import com.waygo.trip.dto.response.TripDraftListResponse;
import com.waygo.trip.dto.response.TripDraftResponse;
import com.waygo.trip.dto.response.TripListResponse;
import com.waygo.trip.dto.response.TripMutationResponse;
import jakarta.servlet.http.HttpServletRequest;
import tools.jackson.databind.JsonNode;

public interface TripService {
  TripDraftResponse createDraft(JsonNode fields);

  TripDraftListResponse listDrafts(HttpServletRequest request);

  TripDraftResponse getDraft(String id);

  TripDraftResponse updateDraft(String id, JsonNode request);

  void deleteDraft(String id);

  TripMutationResponse publishDraft(String id, JsonNode request, HttpServletRequest httpRequest);

  TripMutationResponse createTrip(JsonNode fields, HttpServletRequest httpRequest);

  TripListResponse listTrips(HttpServletRequest request);

  TripDetailResponse getTrip(String id);

  MyTripsResponse listMyTrips(HttpServletRequest request);
}
