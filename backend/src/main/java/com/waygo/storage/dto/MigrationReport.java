package com.waygo.storage.dto;

import java.util.List;

public record MigrationReport(boolean verified, List<Entry> entries) {
  public record Entry(String key, long size, String sha256, boolean referenced, String status) {}
}
