package com.waygo.trip.service.impl;

import com.waygo.relation.service.BlockEffect;
import com.waygo.trip.mapper.TripBlockMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TripBlockServiceImpl implements BlockEffect {
  private final TripBlockMapper mapper;

  public TripBlockServiceImpl(TripBlockMapper mapper) {
    this.mapper = mapper;
  }

  @Override
  @Transactional
  public void prepare(long first, long second) {
    mapper.lockSchedule(Math.min(first, second));
    mapper.lockSchedule(Math.max(first, second));
    for (Long trip : mapper.affectedTrips(first, second)) mapper.lockTrip(trip);
  }

  @Override
  @Transactional
  public void invalidate(long first, long second) {
    mapper.terminatePending(first, second);
    mapper.removeTerminated(first, second);
  }
}
