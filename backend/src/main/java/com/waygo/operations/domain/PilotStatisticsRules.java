package com.waygo.operations.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

public final class PilotStatisticsRules {
  private static final int PAIR = 2;
  private static final int MIN_MYSQL_YEAR = 1000;
  private static final int MAX_MYSQL_YEAR = 9999;
  private static final ZoneId CAMPUS = ZoneId.of("Asia/Shanghai");

  private PilotStatisticsRules() {}

  public record Range(Instant from, Instant until) {}

  public static Range range(String from, String to) {
    try {
      if (from == null
          || to == null
          || !from.matches("\\d{4}-\\d{2}-\\d{2}")
          || !to.matches("\\d{4}-\\d{2}-\\d{2}")) throw ReportRules.invalid();
      LocalDate first = LocalDate.parse(from), last = LocalDate.parse(to);
      if (first.isAfter(last)
          || first.getYear() < MIN_MYSQL_YEAR
          || last.getYear() >= MAX_MYSQL_YEAR) throw ReportRules.invalid();
      return new Range(
          first.atStartOfDay(CAMPUS).toInstant(),
          last.plusDays(1).atStartOfDay(CAMPUS).toInstant());
    } catch (java.time.DateTimeException error) {
      throw ReportRules.invalid();
    }
  }

  public static Double median(List<Double> values) {
    if (values.isEmpty()) return null;
    var sorted = values.stream().sorted().toList();
    int middle = sorted.size() / PAIR;
    return sorted.size() % PAIR == 1
        ? sorted.get(middle)
        : (sorted.get(middle - 1) + sorted.get(middle)) / PAIR;
  }

  public static Double ratio(long numerator, long denominator) {
    return denominator == 0 ? null : (double) numerator / denominator;
  }
}
