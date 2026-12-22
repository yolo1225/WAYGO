package com.waygo.trip.dto.response;

import com.waygo.identity.dto.response.PublicProfileResponse;

public record TripDetailResponse(
    TripSummaryResponse.PlaceValue origin,
    TripSummaryResponse.PlaceValue destination,
    String timeMode,
    String departureStart,
    String departureEnd,
    String arrivalDeadline,
    String travelMode,
    int desiredCompanions,
    Integer passengerSeats,
    String tripId,
    String version,
    String status,
    boolean paused,
    int capacity,
    int confirmedCount,
    int remainingSeats,
    PublicProfileResponse owner,
    String notes,
    String costNotes,
    String updatedAt,
    String groupConversationId,
    String viewerApplicationStatus) {}
