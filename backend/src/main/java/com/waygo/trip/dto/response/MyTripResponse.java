package com.waygo.trip.dto.response;

public record MyTripResponse(
    String tripId,
    String participationId,
    String role,
    String status,
    String originText,
    String destinationText,
    String departureStart,
    String departureEnd,
    String endReason,
    boolean canLeave,
    String groupConversationId) {}
