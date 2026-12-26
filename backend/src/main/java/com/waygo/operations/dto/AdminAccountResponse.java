package com.waygo.operations.dto;

import java.util.List;

public final class AdminAccountResponse {
  private AdminAccountResponse() {}

  public record Item(String userId, String nickname, String status, boolean emailVerified) {}

  public record Page(List<Item> items, String nextCursor) {}

  public record Mutation(String userId, String status) {}
}
