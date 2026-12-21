package com.waygo.trip.dto.response;

import java.util.List;

public record TripListResponse(List<TripSummaryResponse> items, String nextCursor) {}
