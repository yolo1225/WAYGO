package com.waygo.operations.dto;

public record ReportResponse(
    String reportId, String targetKind, String status, String createdAt, String publicResult) {}
