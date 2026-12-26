package com.waygo.operations.dto;

import java.util.List;

public record ReportPage(List<ReportResponse> items, String nextCursor) {}
