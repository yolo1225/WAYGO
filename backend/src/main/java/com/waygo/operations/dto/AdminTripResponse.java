package com.waygo.operations.dto;

import java.util.List;

public final class AdminTripResponse {
  private AdminTripResponse() {}

  public record Item(
      String tripId,
      String version,
      String status,
      boolean paused,
      int capacity,
      int confirmedCount,
      int remainingSeats,
      String ownerId,
      String originText,
      String destinationText) {}

  public record Page(List<Item> items, String nextCursor) {}
}
