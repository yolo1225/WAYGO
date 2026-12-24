package com.waygo.trip.service;

import com.waygo.trip.dto.request.CreateApplicationRequest;
import com.waygo.trip.dto.response.ApplicationListResponse;
import com.waygo.trip.dto.response.ApplicationResponse;
import com.waygo.trip.dto.response.ParticipationLeaveResponse;
import jakarta.servlet.http.HttpServletRequest;

public interface ApplicationService {
  ApplicationResponse apply(
      String tripId, CreateApplicationRequest request, HttpServletRequest httpRequest);

  ApplicationListResponse listForTrip(String tripId, HttpServletRequest request);

  ApplicationListResponse listMine(HttpServletRequest request);

  ApplicationResponse accept(String applicationId, HttpServletRequest request);

  ApplicationResponse reject(String applicationId, HttpServletRequest request);

  ApplicationResponse withdraw(String applicationId, HttpServletRequest request);

  ParticipationLeaveResponse leave(
      String participationId, boolean confirmed, HttpServletRequest request);
}
