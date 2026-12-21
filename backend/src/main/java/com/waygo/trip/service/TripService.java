package com.waygo.trip.service;

import com.waygo.trip.dto.response.TripListResponse;

public interface TripService {
  TripListResponse listTrips();

  void requireTrip(String id);
}
