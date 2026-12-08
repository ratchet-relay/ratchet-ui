package com.ratchetrelay.ui.model.setup;

import com.ratchetrelay.ui.exception.DatabaseOpenException;

/**
 * Why the UI serves nothing but {@code GET /api/setup}: its database or master key cannot be used.
 * Fixed in the environment and by a restart (the database is also retried), never in the wizard. A
 * missing setting stops the start instead (the config file's check). The database's other reasons
 * are those of {@link DatabaseOpenException.Reason}.
 */
public enum Blocked {

  /** The host is not found, or refuses or drops the connection. */
  DATABASE_UNREACHABLE,
  /** The server refused the user or password. */
  DATABASE_AUTH_FAILED,
  /** The database does not exist. */
  DATABASE_NOT_FOUND,
  /** Older than PostgreSQL 14. */
  DATABASE_TOO_OLD,
  /** The user cannot create tables, and migrations wait. */
  CANNOT_CREATE_TABLES,
  /** A migration failed. */
  MIGRATION_FAILED,
  /** Anything else about the database. */
  DATABASE_ERROR,
  /** The master key given is not a key (or its file cannot be used). */
  MASTER_KEY_INVALID,
  /** The master key given is not the one bound to this install. */
  MASTER_KEY_WRONG;

  /**
   * @param reason why the database cannot be opened
   * @return the same reason
   */
  public static Blocked of(DatabaseOpenException.Reason reason) {
    return valueOf(reason.name());
  }
}
