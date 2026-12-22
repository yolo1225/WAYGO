package com.waygo.trip.dto.response;

import java.util.List;

public record ApplicationListResponse(List<ApplicationResponse> items, String nextCursor) {}
