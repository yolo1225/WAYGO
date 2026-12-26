package com.waygo;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.waygo.operations.migration.PlaceNormalizationMigration;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.flywaydb.core.api.migration.Context;
import org.junit.jupiter.api.Test;

class PlaceNormalizationMigrationTest {
  @Test
  void legacyNamesUseExpandingRootLowercaseRatherThanDatabaseLowercase() throws Exception {
    var context = mock(Context.class);
    var connection = mock(Connection.class);
    var statement = mock(Statement.class);
    var rows = mock(ResultSet.class);
    var update = mock(PreparedStatement.class);
    when(context.getConnection()).thenReturn(connection);
    when(connection.createStatement()).thenReturn(statement);
    when(statement.executeQuery(anyString())).thenReturn(rows);
    when(rows.next()).thenReturn(true, false);
    when(rows.getLong("id")).thenReturn(9L);
    when(rows.getString("name")).thenReturn("\u3000İ\t  Station\u00a0");
    when(connection.prepareStatement(anyString())).thenReturn(update);
    new PlaceNormalizationMigration().migrate(context);
    verify(update).setString(1, "İ Station");
    verify(update).setString(2, "i\u0307 station");
    verify(update).setLong(3, 9L);
    verify(update).executeBatch();
  }

  @Test
  void legacyCollisionsFailBeforeAnyDdlOrDataChanges() throws Exception {
    var context = mock(Context.class);
    var connection = mock(Connection.class);
    var statement = mock(Statement.class);
    var rows = mock(ResultSet.class);
    when(context.getConnection()).thenReturn(connection);
    when(connection.createStatement()).thenReturn(statement);
    when(statement.executeQuery(anyString())).thenReturn(rows);
    when(rows.next()).thenReturn(true, true, false);
    when(rows.getLong("id")).thenReturn(1L, 2L);
    when(rows.getString("name")).thenReturn("I Station", "  i\tStation  ");
    assertThatThrownBy(() -> new PlaceNormalizationMigration().migrate(context))
        .isInstanceOf(SQLException.class);
    verify(statement, never()).execute(anyString());
    verify(connection, never()).prepareStatement(anyString());
  }
}
