package com.waygo;

import static org.assertj.core.api.Assertions.*;

import com.waygo.trip.service.ApplicationService;
import com.waygo.trip.service.TripService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.testcontainers.containers.MySQLContainer;
import tools.jackson.databind.ObjectMapper;

class TripLifecycleIT {
  private JdbcTemplate jdbc;
  private long owner;
  private long member;

  @Test
  void cancellationAndLeavePersistAndRollbackAtomically() {
    try (var db =
        new MySQLContainer<>("mysql:8.4").withCommand("--log-bin-trust-function-creators=1")) {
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
        jdbc = app.getBean(JdbcTemplate.class);
        owner = user();
        member = user();
        var trips = app.getBean(TripService.class);
        var applications = app.getBean(ApplicationService.class);
        for (boolean leave : new boolean[] {false, true}) {
          long[] ids = fixture();
          long trip = ids[0], participation = ids[1], pending = ids[2], card = ids[3];
          MockHttpServletRequest request = bind(leave ? member : owner);
          jdbc.execute(
              "CREATE TRIGGER fail_notification BEFORE INSERT ON notification FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected notification failure'");
          try {
            assertThatThrownBy(
                    () -> {
                      if (leave) applications.leave(Long.toString(participation), true, request);
                      else
                        trips.cancelTrip(
                            Long.toString(trip),
                            new ObjectMapper().createObjectNode().put("confirmed", true),
                            request);
                    })
                .isInstanceOf(RuntimeException.class);
          } finally {
            jdbc.execute("DROP TRIGGER fail_notification");
          }
          assertThat(value("select status from trip where id=?", trip)).isEqualTo(1);
          assertThat(
                  value(
                      "select count(*) from current_participation where participation_id=?",
                      participation))
              .isEqualTo(1);
          assertThat(
                  value(
                      "select count(*) from contact_card where id=? and invalidated_at is null",
                      card))
              .isEqualTo(1);
          assertThat(
                  value(
                      "select count(*) from trip_participation where id=? and ended_at is null",
                      participation))
              .isEqualTo(1);
          if (leave) applications.leave(Long.toString(participation), true, request);
          else
            trips.cancelTrip(
                Long.toString(trip),
                new ObjectMapper().createObjectNode().put("confirmed", true),
                request);
          assertThat(
                  value(
                      "select count(*) from current_participation where participation_id=?",
                      participation))
              .isZero();
          assertThat(
                  value(
                      "select count(*) from contact_card where id=? and invalidated_at is not null",
                      card))
              .isEqualTo(1);
          assertThat(value("select end_reason from trip_participation where id=?", participation))
              .isEqualTo(leave ? 1 : 2);
          if (leave) {
            assertThat(value("select confirmed_count from trip where id=?", trip)).isZero();
            assertThat(
                    value(
                        "select count(*) from current_application where application_id=?", pending))
                .isEqualTo(1);
          } else {
            assertThat(value("select status from trip where id=?", trip)).isEqualTo(2);
            assertThat(value("select status from trip_application where id=?", pending))
                .isEqualTo(5);
            assertThat(value("select count(*) from current_application where trip_id=?", trip))
                .isZero();
            assertThat(value("select count(*) from current_participation where trip_id=?", trip))
                .isZero();
          }
          assertThat(value("select count(*) from notification where trip_id=?", trip))
              .isGreaterThan(0);
        }
      } finally {
        RequestContextHolder.resetRequestAttributes();
      }
    }
  }

  private MockHttpServletRequest bind(long user) {
    var request = new MockHttpServletRequest();
    request.setAttribute("waygo.userId", user);
    request.addHeader("Idempotency-Key", UUID.randomUUID().toString());
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    return request;
  }

  private int value(String sql, long id) {
    return jdbc.queryForObject(sql, Integer.class, id);
  }

  private long id(String sql, Object... args) {
    return jdbc.queryForObject(sql, Long.class, args);
  }

  private long user() {
    String email = UUID.randomUUID() + "@example.invalid";
    jdbc.update(
        "insert into user_account(email_normalized,password_hash,created_at) values (?, 'unused',utc_timestamp(3))",
        email);
    long user = id("select id from user_account where email_normalized=?", email);
    jdbc.update(
        "insert into user_profile(user_id,nickname,updated_at) values (?,'fixture',utc_timestamp(3))",
        user);
    jdbc.update("insert into user_schedule_lock(user_id) values (?)", user);
    return user;
  }

  private long[] fixture() {
    jdbc.update(
        "insert into trip(owner_id,origin_text,destination_text,origin_search,destination_search,trip_date,time_mode,departure_start,departure_end,travel_mode,desired_companions,confirmed_count,created_at,updated_at) values (?,'a','b','a','b','2035-01-01',1,'2035-01-01 08:00:00','2035-01-01 08:00:00',1,1,1,utc_timestamp(3),utc_timestamp(3))",
        owner);
    long trip = id("select max(id) from trip");
    jdbc.update(
        "insert into trip_participation(trip_id,user_id,kind,joined_at) values (?,?,1,utc_timestamp(3))",
        trip,
        owner);
    long ownerParticipation = id("select max(id) from trip_participation");
    jdbc.update(
        "insert into current_participation(trip_id,user_id,participation_id) values (?,?,?)",
        trip,
        owner,
        ownerParticipation);
    jdbc.update(
        "insert into trip_application(trip_id,user_id,status,created_at,resolved_at) values (?,?,2,utc_timestamp(3),utc_timestamp(3))",
        trip,
        member);
    long accepted = id("select max(id) from trip_application");
    jdbc.update(
        "insert into trip_participation(trip_id,user_id,application_id,kind,joined_at) values (?,?,?,2,utc_timestamp(3))",
        trip,
        member,
        accepted);
    long participation = id("select max(id) from trip_participation");
    jdbc.update(
        "insert into current_participation(trip_id,user_id,participation_id) values (?,?,?)",
        trip,
        member,
        participation);
    long applicant = user();
    jdbc.update(
        "insert into trip_application(trip_id,user_id,status,created_at) values (?,?,1,utc_timestamp(3))",
        trip,
        applicant);
    long pending = id("select max(id) from trip_application");
    jdbc.update(
        "insert into current_application(trip_id,user_id,application_id) values (?,?,?)",
        trip,
        applicant,
        pending);
    jdbc.update(
        "insert ignore into user_pair(low_user_id,high_user_id) values (?,?)", owner, member);
    long pair =
        id("select id from user_pair where low_user_id=? and high_user_id=?", owner, member);
    jdbc.update(
        "insert into contact_request(trip_id,pair_id,requester_id,recipient_id,requester_participation_id,recipient_participation_id,status,created_at) values (?,?,?,?,?,?,2,utc_timestamp(3))",
        trip,
        pair,
        owner,
        member,
        ownerParticipation,
        participation);
    long contact = id("select max(id) from contact_request");
    jdbc.update(
        "insert into contact_card(request_id,sender_id,recipient_id,kind,created_at) values (?,?,?,1,utc_timestamp(3))",
        contact,
        owner,
        member);
    return new long[] {trip, participation, pending, id("select max(id) from contact_card")};
  }
}
