package com.waygo.operations.service.impl;

import com.waygo.identity.service.PermissionService;
import com.waygo.operations.domain.PilotStatisticsRules;
import com.waygo.operations.dto.PilotStatisticsResponse;
import com.waygo.operations.mapper.PilotStatisticsMapper;
import com.waygo.operations.service.PilotStatisticsService;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PilotStatisticsServiceImpl implements PilotStatisticsService {
  private static final int CANCELLED = 2;
  private static final int REPEAT_TRIPS = 2;
  private final PilotStatisticsMapper mapper;
  private final PermissionService permissions;
  private final Clock clock;

  public PilotStatisticsServiceImpl(
      PilotStatisticsMapper mapper, PermissionService permissions, Clock clock) {
    this.mapper = mapper;
    this.permissions = permissions;
    this.clock = clock;
  }

  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Snapshot query(long actor, String from, String to) {
    permissions.requireRole(actor, "operator");
    var range = PilotStatisticsRules.range(from, to);
    var asOf = clock.instant();
    var first = Timestamp.from(range.from());
    var until = Timestamp.from(range.until());
    var rows = mapper.cohort(first, until, Timestamp.from(asOf));
    long applied = 0, confirmed = 0, cancelled = 0, expired = 0, reported = 0;
    var seconds = new java.util.ArrayList<Double>();
    for (var row : rows) {
      if (truth(row.get("applied"))) applied++;
      if (row.get("first_seconds") instanceof Number value) {
        confirmed++;
        seconds.add(value.doubleValue());
      }
      if (((Number) row.get("status")).intValue() == CANCELLED) cancelled++;
      if (truth(row.get("expired"))) expired++;
      if (truth(row.get("reported"))) reported++;
    }
    var users = new HashMap<Long, Set<Long>>();
    for (var row : mapper.participants(first, until))
      users
          .computeIfAbsent(((Number) row.get("user_id")).longValue(), ignored -> new HashSet<>())
          .add(((Number) row.get("trip_id")).longValue());
    long repeated = users.values().stream().filter(trips -> trips.size() >= REPEAT_TRIPS).count();
    var statistics =
        new PilotStatisticsResponse(
            rows.size(),
            applied,
            confirmed,
            cancelled,
            expired,
            PilotStatisticsRules.median(seconds),
            PilotStatisticsRules.ratio(repeated, users.size()),
            PilotStatisticsRules.ratio(reported, rows.size()));
    String coverage = mapper.coverageStart();
    return new Snapshot(statistics, asOf, coverage == null ? "unknown" : coverage);
  }

  private static boolean truth(Object value) {
    return Boolean.TRUE.equals(value) || value instanceof Number n && n.intValue() != 0;
  }
}
