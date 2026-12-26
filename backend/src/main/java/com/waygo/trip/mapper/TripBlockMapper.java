package com.waygo.trip.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TripBlockMapper {
  Long lockSchedule(long userId);

  List<Long> affectedTrips(@Param("first") long first, @Param("second") long second);

  Long lockTrip(long tripId);

  void terminatePending(@Param("first") long first, @Param("second") long second);

  void removeTerminated(@Param("first") long first, @Param("second") long second);
}
