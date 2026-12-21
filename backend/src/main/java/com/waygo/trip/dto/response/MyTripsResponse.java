package com.waygo.trip.dto.response;

import java.util.List;

public record MyTripsResponse(List<MyTripResponse> items, String nextCursor) {}
