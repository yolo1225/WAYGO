package com.waygo.operations.dto;

public record PilotStatisticsResponse(
    long published,
    long withApplications,
    long everConfirmed,
    long cancelled,
    long expired,
    Double medianFirstConfirmationSeconds,
    Double repeatUserRate,
    Double reportedTripRate) {}
