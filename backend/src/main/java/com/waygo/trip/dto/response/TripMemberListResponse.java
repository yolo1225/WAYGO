package com.waygo.trip.dto.response;

import java.util.List;

public record TripMemberListResponse(List<Member> items, String nextCursor) {
  public record Member(String participationId, String userId, String role, String nickname) {}
}
