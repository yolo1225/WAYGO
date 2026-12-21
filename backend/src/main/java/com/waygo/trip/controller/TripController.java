package com.waygo.trip.controller;

import com.waygo.trip.dto.response.TripListResponse;
import com.waygo.trip.service.TripService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class TripController {
  private final TripService trips;

  public TripController(TripService trips) {
    this.trips = trips;
  }

  @GetMapping("/trips")
  public TripListResponse trips() {
    return trips.listTrips();
  }

  @GetMapping("/trips/{id}")
  public void trip(@PathVariable String id) {
    trips.requireTrip(id);
  }
}
