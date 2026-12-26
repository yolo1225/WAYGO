package com.waygo.operations.dto;

import java.util.List;

public record PlaceResponse(String placeId, String name, boolean enabled) {
  public record Page(List<PlaceResponse> items, String nextCursor) {}
}
