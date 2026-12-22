package com.waygo.trip.dto.response;

public record ApplicationTripSummary(
    String originText, String destinationText, String departureStart, String status) {}
