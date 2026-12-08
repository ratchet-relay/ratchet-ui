package com.ratchetrelay.ui.exception;

import java.io.Serial;

/**
 * The database cannot be opened: unreachable, refused, missing, too old, not writable, or its
 * migrations failed. The message never holds the password.
 */
public final class DatabaseOpenException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  /** Why: the {@code reason} of the problem and of {@code blocked} in {@code GET /api/setup}. */
  public enum Reason {
    /** The host is not found, or refuses or drops the connection. */
    DATABASE_UNREACHABLE,
    /** The server refused the user or password ({@code pg_hba} included). */
    DATABASE_AUTH_FAILED,
    /** The database named in the URL does not exist. */
    DATABASE_NOT_FOUND,
    /** Older than PostgreSQL 14. */
    DATABASE_TOO_OLD,
    /** The user cannot create tables in the schema, and migrations are waiting. */
    CANNOT_CREATE_TABLES,
    /** A migration failed. */
    MIGRATION_FAILED,
    /** Anything else. */
    DATABASE_ERROR
  }

  private final Reason reason;

  /**
   * @param reason why
   * @param message what failed; never the password
   * @param cause the cause, or null
   */
  public DatabaseOpenException(Reason reason, String message, Throwable cause) {
    super(message, cause);
    this.reason = reason;
  }

  /**
   * @return why
   */
  public Reason reason() {
    return reason;
  }
}
