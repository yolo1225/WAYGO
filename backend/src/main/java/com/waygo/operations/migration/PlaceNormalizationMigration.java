package com.waygo.operations.migration;

import java.sql.SQLException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.migration.Context;
import org.flywaydb.core.api.migration.JavaMigration;
import org.springframework.stereotype.Component;

/** V10 uses the same Java case mapping as new writes, including expanding Unicode lowercase. */
@Component
public class PlaceNormalizationMigration implements JavaMigration {
  private static final int CHECKSUM = 1;
  private static final int MAX_NAME = 120;
  private static final int SEARCH_PARAMETER = 2;
  private static final int ID_PARAMETER = 3;

  @Override
  public MigrationVersion getVersion() {
    return MigrationVersion.fromVersion("10");
  }

  @Override
  public String getDescription() {
    return "place normalized names";
  }

  @Override
  public Integer getChecksum() {
    return CHECKSUM;
  }

  @Override
  public boolean canExecuteInTransaction() {
    return false;
  }

  @Override
  public void migrate(Context context) throws SQLException {
    var names = new LinkedHashMap<Long, String>();
    var unique = new HashSet<String>();
    // Freeze this normalization for migration reproducibility; do not call evolving domain code.
    try (var statement = context.getConnection().createStatement();
        var rows = statement.executeQuery("SELECT id,name FROM place ORDER BY id")) {
      while (rows.next()) {
        String name =
            rows.getString("name").replaceAll("[\\p{javaWhitespace}\\p{Z}]+", " ").strip();
        if (name.isEmpty()
            || name.codePointCount(0, name.length()) > MAX_NAME
            || !unique.add(name.toLowerCase(Locale.ROOT)))
          throw new SQLException("Existing place names require explicit reconciliation before V10");
        names.put(rows.getLong("id"), name);
      }
    }
    // Stage the new index values so old keys cannot cause false conflicts during normalization.
    try (var statement = context.getConnection().createStatement()) {
      statement.execute(
          "ALTER TABLE place ADD COLUMN search_name_v10 VARCHAR(360) COLLATE utf8mb4_0900_bin NULL");
    }
    try (var update =
        context
            .getConnection()
            .prepareStatement("UPDATE place SET name=?,search_name_v10=? WHERE id=?")) {
      for (var entry : names.entrySet()) {
        update.setString(1, entry.getValue());
        update.setString(SEARCH_PARAMETER, entry.getValue().toLowerCase(Locale.ROOT));
        update.setLong(ID_PARAMETER, entry.getKey());
        update.addBatch();
      }
      update.executeBatch();
    }
    try (var statement = context.getConnection().createStatement()) {
      statement.execute(
          "ALTER TABLE place DROP INDEX uk_place_1, DROP COLUMN search_name, CHANGE COLUMN search_name_v10 search_name VARCHAR(360) COLLATE utf8mb4_0900_bin NOT NULL, ADD UNIQUE KEY uk_place_1(search_name)");
    }
  }
}
