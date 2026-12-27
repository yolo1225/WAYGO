package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.MySQLContainer;

class MigrationIT {
  @Test
  void installOnEmptyDatabase() {
    verifySchema(false);
  }

  @Test
  void upgradeExistingAccount() {
    verifySchema(true);
  }

  private void verifySchema(boolean upgrade) {
    try (var db = new MySQLContainer<>("mysql:8.4")) {
      db.start();
      if (upgrade) {
        var baseline =
            Flyway.configure()
                .dataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword())
                .target("1")
                .load();
        baseline.migrate();
        new JdbcTemplate(baseline.getConfiguration().getDataSource())
            .update(
                "insert into user_account(email_normalized,password_hash,created_at) values ('fixture@example.invalid','unused',utc_timestamp())");
        new JdbcTemplate(baseline.getConfiguration().getDataSource())
            .update(
                "INSERT INTO place(name,search_name) VALUES(?,?)",
                "\u3000İ\t  Station\u00a0",
                "legacy");
      }
      try (var app =
          new SpringApplicationBuilder(WaygoApplication.class)
              .profiles("integration")
              .run(
                  "--server.port=0",
                  "--waygo.storage.provider=local",
                  "--waygo.avatar-upload-enabled=true",
                  "--spring.datasource.url=" + db.getJdbcUrl(),
                  "--spring.datasource.username=" + db.getUsername(),
                  "--spring.datasource.password=" + db.getPassword())) {
        app.getBean(Flyway.class).validate();
        var jdbc = app.getBean(JdbcTemplate.class);
        assertThat(
                jdbc.queryForObject(
                    "SELECT COUNT(*) FROM flyway_schema_history WHERE version='10' AND success=1",
                    Integer.class))
            .isOne();
        assertThat(
                jdbc.queryForObject(
                    "SELECT character_maximum_length FROM information_schema.columns WHERE table_schema=database() AND table_name='place' AND column_name='search_name'",
                    Integer.class))
            .isEqualTo(360);
        if (upgrade) {
          assertThat(jdbc.queryForObject("SELECT name FROM place", String.class))
              .isEqualTo("İ Station");
          assertThat(jdbc.queryForObject("SELECT search_name FROM place", String.class))
              .isEqualTo("i\u0307 station");
        }
        assertThat(jdbc.queryForObject("select count(*) from trip_draft", Integer.class)).isZero();
        assertThat(
                jdbc.queryForObject(
                    "select count(*) from role where code='operator'", Integer.class))
            .isOne();
        assertThat(jdbc.queryForObject("select count(*) from user_account", Integer.class))
            .isEqualTo(upgrade ? 1 : 0);
        assertThat(jdbc.queryForObject("select count(*) from mail_task", Integer.class)).isZero();
        assertThat(
                jdbc.queryForObject(
                    "select count(*) from information_schema.columns where table_schema=database() and table_name='notification' and column_name in ('report_id','contact_request_id','contact_card_id')",
                    Integer.class))
            .isEqualTo(3);
        assertThat(
                jdbc.queryForObject(
                    "select count(*) from information_schema.columns where table_schema=database() and table_name='contact_request' and column_name in ('requester_card_decision','recipient_card_decision','closed_at')",
                    Integer.class))
            .isEqualTo(3);
        assertThat(
                jdbc.queryForObject(
                    "select is_nullable from information_schema.columns where table_schema=database() and table_name='notification' and column_name='trip_id'",
                    String.class))
            .isEqualTo("YES");
        assertThat(
                jdbc.queryForObject(
                    "select count(*) from information_schema.columns where table_schema=database() and table_name='mail_task' and column_name='recipient_email'",
                    Integer.class))
            .isOne();
        assertThat(jdbc.queryForObject("select count(*) from user_profile", Integer.class))
            .isEqualTo(upgrade ? 1 : 0);
      }
    }
  }
}
