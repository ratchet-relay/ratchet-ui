package com.ratchetrelay.ui.exception;

import java.io.Serial;

/**
 * The database is not open yet: the wizard's database step opens it. Answered 503 {@code
 * noDatabase}.
 */
public final class DatabaseClosedException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  /** A closed database. */
  public DatabaseClosedException() {
    super("the database is not open yet: setup's database step opens it");
  }
}
