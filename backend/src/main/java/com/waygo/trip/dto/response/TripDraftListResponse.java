package com.waygo.trip.dto.response;

import java.util.List;

public record TripDraftListResponse(List<TripDraftResponse> items, String nextCursor) {}
