package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;

import com.waygo.trip.service.TripExpiryService;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.MySQLContainer;

class TripExpiryIT {
  @Test
  void expiresAtExactDepartureEndAndPersistsTerminalState() {
    try (var db = new MySQLContainer<>("mysql:8.4")) {
      db.start();
      try (var app =
          new SpringApplicationBuilder(WaygoApplication.class)
              .profiles("integration")
              .run(
                  "--server.port=0",
                  "--waygo.storage.provider=local",
                  "--waygo.avatar-upload-enabled=true",
                  "--spring.datasource.url=" + db.getJdbcUrl() + "?serverTimezone=UTC",
                  "--spring.datasource.username=" + db.getUsername(),
                  "--spring.datasource.password=" + db.getPassword())) {
        JdbcTemplate jdbc = app.getBean(JdbcTemplate.class);
        jdbc.update(
            "insert into user_account(email_normalized,password_hash,created_at) values (?,?,utc_timestamp(3))",
            "expiry@example.invalid",
            "unused");
        long userId = jdbc.queryForObject("select last_insert_id()", Long.class);
        jdbc.update(
            "insert into user_profile(user_id,nickname,updated_at) values (?,?,utc_timestamp(3))",
            userId,
            "过期测试");
        jdbc.update("insert into user_schedule_lock(user_id) values (?)", userId);
        Instant end = Instant.parse("2027-01-08T08:30:00Z");
        jdbc.update(
            "insert into trip(owner_id,origin_text,destination_text,origin_search,destination_search,trip_date,time_mode,departure_start,departure_end,travel_mode,desired_companions,created_at,updated_at) values (?,?,?,?,?,?,?,?,?,?,?,utc_timestamp(3),utc_timestamp(3))",
            userId,
            "起点",
            "终点",
            "起点",
            "终点",
            java.sql.Date.valueOf("2027-01-08"),
            1,
            java.sql.Timestamp.from(end),
            java.sql.Timestamp.from(end),
            1,
            1);
        long tripId = jdbc.queryForObject("select last_insert_id()", Long.class);

        jdbc.update(
            "insert into user_account(email_normalized,password_hash,created_at) values ('pending@example.invalid','unused',utc_timestamp(3))");
        long pendingUser =
            jdbc.queryForObject(
                "select id from user_account where email_normalized='pending@example.invalid'",
                Long.class);
        jdbc.update(
            "insert into trip_application(trip_id,user_id,status,created_at) values (?,?,1,utc_timestamp(3))",
            tripId,
            pendingUser);
        long applicationId =
            jdbc.queryForObject(
                "select id from trip_application where trip_id=?", Long.class, tripId);
        jdbc.update(
            "insert into current_application(trip_id,user_id,application_id) values (?,?,?)",
            tripId,
            pendingUser,
            applicationId);
        jdbc.update(
            "insert into trip_participation(trip_id,user_id,kind,joined_at) values (?,?,1,utc_timestamp(3))",
            tripId,
            userId);
        long participationId =
            jdbc.queryForObject(
                "select id from trip_participation where trip_id=?", Long.class, tripId);
        jdbc.update(
            "insert into current_participation(trip_id,user_id,participation_id) values (?,?,?)",
            tripId,
            userId,
            participationId);
        TripExpiryService expiry = app.getBean(TripExpiryService.class);
        assertThat(expiry.expireOne(tripId, end.minusMillis(1))).isFalse();
        boolean expired = expiry.expireOne(tripId, end);
        assertThat(expiry.expireOne(tripId, end.plusSeconds(1))).isFalse();

        assertThat(expired).isTrue();
        assertThat(
                jdbc.queryForObject(
                    "select status from trip_application where id=?", Integer.class, applicationId))
            .isEqualTo(5);
        assertThat(
                jdbc.queryForObject(
                    "select close_reason from trip_application where id=?",
                    Integer.class,
                    applicationId))
            .isEqualTo(5);
        assertThat(
                jdbc.queryForObject(
                    "select count(*) from current_application where trip_id=?",
                    Integer.class,
                    tripId))
            .isZero();
        assertThat(
                jdbc.queryForObject(
                    "select count(*) from current_participation where trip_id=?",
                    Integer.class,
                    tripId))
            .isZero();
        assertThat(
                jdbc.queryForObject(
                    "select end_reason from trip_participation where id=?",
                    Integer.class,
                    participationId))
            .isEqualTo(3);
        assertThat(
                jdbc.queryForObject(
                    "select count(*) from outbox_event where aggregate_id=? and event_type='TRIP_EXPIRED'",
                    Integer.class,
                    tripId))
            .isEqualTo(1);

        assertThat(jdbc.queryForObject("select status from trip where id=?", Integer.class, tripId))
            .isEqualTo(3);
        assertThat(
                jdbc.queryForObject(
                    "select ended_at is not null from trip where id=?", Boolean.class, tripId))
            .isTrue();
      }
    }
  }
}
