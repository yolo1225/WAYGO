package com.waygo.storage.exception;

/** Only local, sanitized diagnostics belong here; never wrap SDK or JDBC exceptions. */
public final class MigrationException extends RuntimeException {
  public MigrationException(String message) {
    super(message);
  }
}
