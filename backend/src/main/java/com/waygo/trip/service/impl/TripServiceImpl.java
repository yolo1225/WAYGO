package com.waygo.trip.service.impl;

import com.waygo.identity.service.AuthService;
import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import com.waygo.trip.dto.response.TripListResponse;
import com.waygo.trip.service.TripService;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class TripServiceImpl implements TripService {
  private final AuthService auth;

  public TripServiceImpl(AuthService auth) {
    this.auth = auth;
  }

  @Override
  public TripListResponse listTrips() {
    auth.requireEligibleUser();
    return new TripListResponse(List.of(), null);
  }

  @Override
  public void requireTrip(String id) {
    auth.requireEligibleUser();
    throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "行程不存在");
  }
}
