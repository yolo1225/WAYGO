package com.waygo.trip.dto.response;

public record ApplicationResponse(
    String applicationId,
    String tripId,
    String userId,
    String status,
    String closeReason,
    String note,
    String participationId,
    String groupConversationId,
    String endReason,
    ApplicationTripSummary tripSummary,
    String createdAt,
    ApplicationApplicant applicant) {}
