package com.waygo.relation.dto;

import java.util.List;

public record BlockPage(List<Item> items, String nextCursor) {
  public record Item(String userId, String nickname, String blockedAt) {}
}
