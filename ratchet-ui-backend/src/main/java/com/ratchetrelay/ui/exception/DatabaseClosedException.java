package com.ratchetrelay.ui.exception;

import java.io.Serial;

/**
 * The database is not open (yet, or no longer: it is retried, and the UI is blocked meanwhile).
 * Answered 503 with no reason.
 */
public final class DatabaseClosedException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  /** A closed database. */
  public DatabaseClosedException() {
    super("the database is not open: see the log");
  }
}
