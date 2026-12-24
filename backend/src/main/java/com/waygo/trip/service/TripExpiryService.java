package com.waygo.trip.service;

import com.waygo.chat.service.TripChatLifecycleService;
import com.waygo.contact.service.TripContactLifecycleService;
import com.waygo.events.service.NotificationEventService;
import com.waygo.trip.mapper.TripMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TripExpiryService {
  private static final int DEFAULT_BATCH_SIZE = 100;
  private static final int REASON_EXPIRED_APPLICATION = 5;
  private static final int REASON_EXPIRED_PARTICIPATION = 3;
  private static final int REASON_EXPIRED_CONTACT = 4;
  private final TripMapper mapper;
  private final Clock clock;
  private final NotificationEventService events;
  private final TripContactLifecycleService contacts;

  public TripExpiryService(TripMapper mapper) {
    this(
        mapper,
        Clock.systemUTC(),
        new com.waygo.trip.service.impl.TripLifecycleAdapters(mapper),
        new com.waygo.trip.service.impl.TripLifecycleAdapters(mapper),
        new com.waygo.trip.service.impl.TripLifecycleAdapters(mapper));
  }

  public TripExpiryService(TripMapper mapper, Clock clock) {
    this(
        mapper,
        clock,
        new com.waygo.trip.service.impl.TripLifecycleAdapters(mapper),
        new com.waygo.trip.service.impl.TripLifecycleAdapters(mapper),
        new com.waygo.trip.service.impl.TripLifecycleAdapters(mapper));
  }

  public TripExpiryService(
      TripMapper mapper,
      Clock clock,
      NotificationEventService events,
      TripContactLifecycleService contacts,
      TripChatLifecycleService chat) {
    this.mapper = mapper;
    this.clock = clock;
    this.events = events;
    this.contacts = contacts;
  }

  @Autowired
  public TripExpiryService(
      TripMapper mapper, NotificationEventService events, TripContactLifecycleService contacts) {
    this.mapper = mapper;
    this.clock = Clock.systemUTC();
    this.events = events;
    this.contacts = contacts;
  }

  @Transactional
  @Scheduled(fixedDelayString = "${waygo.trip.expiry.fixed-delay:30000}")
  public void scheduledExpire() {
    expireDueTrips(clock.instant(), DEFAULT_BATCH_SIZE);
  }

  @Transactional
  public int expireDueTrips(Instant now, int batchSize) {
    int count = 0;
    List<Long> ids = mapper.findDueTripIds(Timestamp.from(now), batchSize);
    for (Long id : ids) if (expireOne(id, now)) count++;
    return count;
  }

  @Transactional
  public boolean expireOne(long tripId, Instant now) {
    List<Map<String, Object>> rows = mapper.findTripForUpdate(tripId);
    if (rows.isEmpty()) return false;
    Map<String, Object> trip = rows.getFirst();
    if (number(trip, "status") != 1 || number(trip, "departureEnd") > now.toEpochMilli())
      return false;
    List<Map<String, Object>> members = mapper.currentMembers(tripId);
    List<Map<String, Object>> pendingRows = mapper.pendingApplications(tripId);
    for (Map<String, Object> pending : pendingRows) {
      long applicationId = number(pending, "id");
      if (mapper.terminateApplication(applicationId, REASON_EXPIRED_APPLICATION) == 1)
        mapper.removeCurrentApplication(applicationId);
    }
    mapper.endTripParticipations(tripId, REASON_EXPIRED_PARTICIPATION);
    mapper.removeTripCurrentParticipations(tripId);
    contacts.invalidate(tripId, REASON_EXPIRED_CONTACT);
    if (mapper.expireTrip(tripId, Timestamp.from(now)) != 1) return false;
    long eventId = events.createEvent("TRIP_EXPIRED", tripId);
    events.notifyMembers(members, tripId, eventId, "TRIP_EXPIRED");
    for (Map<String, Object> pending : pendingRows)
      if (pending.containsKey("userId"))
        events.notifyUser(number(pending, "userId"), tripId, eventId, "TRIP_EXPIRED");
    return true;
  }

  private static long number(Map<String, Object> row, String key) {
    Object value = row.get(key);
    if (value instanceof java.util.Date date) return date.getTime();
    if (value instanceof Number number) return number.longValue();
    if (value instanceof java.time.LocalDateTime dateTime)
      return dateTime.toInstant(java.time.ZoneOffset.UTC).toEpochMilli();
    return java.time.LocalDateTime.parse(String.valueOf(value))
        .toInstant(java.time.ZoneOffset.UTC)
        .toEpochMilli();
  }
}
