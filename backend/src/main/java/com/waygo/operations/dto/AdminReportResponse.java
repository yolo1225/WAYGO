package com.waygo.operations.dto;

import java.util.List;
import java.util.Map;

public final class AdminReportResponse {
  private AdminReportResponse() {}

  public record Page<T>(List<T> items, String nextCursor) {}

  public record Summary(
      String reportId, String targetKind, String status, String assigneeId, String createdAt) {}

  public record Handler(String userId, String nickname) {}

  public record Assignment(String reportId, String assigneeId) {}

  public record Mutation(String reportId, String status, String publicResult) {}

  public record Action(
      String action,
      String actorId,
      String createdAt,
      String internalNote,
      String publicResult,
      String assigneeId) {}

  public record Detail(
      String reportId,
      String targetKind,
      String status,
      String createdAt,
      String publicResult,
      String targetId,
      String reason,
      List<Map<String, Object>> evidence,
      List<Action> actions) {}
}
