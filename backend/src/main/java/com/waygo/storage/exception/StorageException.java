package com.waygo.storage.exception;

/** Deliberately excludes SDK messages, response bodies and credentials. */
public final class StorageException extends RuntimeException {
  public enum Kind {
    NOT_FOUND,
    CONFLICT,
    UNAVAILABLE
  }

  private final Kind kind;

  public StorageException(Kind kind) {
    super("Avatar storage: " + kind.name());
    this.kind = kind;
  }

  public Kind kind() {
    return kind;
  }
}
