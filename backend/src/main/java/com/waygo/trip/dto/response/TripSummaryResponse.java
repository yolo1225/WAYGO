package com.waygo.trip.dto.response;

import com.waygo.identity.dto.response.PublicProfileResponse;

public record TripSummaryResponse(
    String tripId,
    PlaceValue origin,
    PlaceValue destination,
    String departureStart,
    String departureEnd,
    String travelMode,
    int remainingSeats,
    PublicProfileResponse owner) {
  public record PlaceValue(String placeId, String text) {}
}
