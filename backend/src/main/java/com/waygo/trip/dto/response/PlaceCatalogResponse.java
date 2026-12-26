package com.waygo.trip.dto.response;

import java.util.List;

public record PlaceCatalogResponse(List<Item> items, String nextCursor) {
  public record Item(String placeId, String name) {}
}
