package com.waygo.trip.dto.response;

public record TripMutationResponse(
    String tripId,
    String version,
    String status,
    boolean paused,
    int capacity,
    int confirmedCount,
    int remainingSeats) {}
