package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.exception.DatabaseClosedException;
import com.ratchetrelay.ui.exception.DatabaseOpenException;
import com.ratchetrelay.ui.model.setup.DatabaseConfig;
import com.ratchetrelay.ui.model.setup.DatabaseServer;
import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The UI's PostgreSQL database. Closed until opened: at start when its settings are in force, or by
 * the wizard's database step. Opening runs the Flyway migrations, then publishes {@link
 * com.ratchetrelay.ui.event.DatabaseOpenedEvent}. Once open it stays open.
 */
public interface Database {

  /**
   * The JDBC client over the pool.
   *
   * @return the client
   * @throws DatabaseClosedException while it is closed
   */
  JdbcClient jdbc();

  /**
   * Runs work in one transaction: every {@link #jdbc()} call in it commits together, or none does
   * when it throws.
   *
   * @param work the work
   * @param <T> what it returns
   * @return what the work returned
   * @throws DatabaseClosedException while it is closed
   */
  <T> T inTransaction(Supplier<T> work);

  /**
   * What the open found: server, version, database, user.
   *
   * @return the server
   * @throws DatabaseClosedException while it is closed
   */
  DatabaseServer server();

  /**
   * @return whether it is open
   */
  boolean isOpen();

  /**
   * Opens it now: connects, checks the version, the right to create tables when migrations wait,
   * runs them, and publishes the event.
   *
   * @param config where it is
   * @return what was opened
   * @throws DatabaseOpenException when it cannot be opened (the reason says why)
   * @throws IllegalStateException when it is open already
   */
  DatabaseServer open(DatabaseConfig config);

  /**
   * Opens it now, or, when that fails, again every {@code every} in the background until it opens:
   * for the settings in force at start (a database that comes up after the UI).
   *
   * @param config where it is
   * @param every the wait between tries
   * @return the first try's failure, empty when it opened
   */
  Optional<DatabaseOpenException> openOrRetry(DatabaseConfig config, Duration every);

  /**
   * The last failure while it retries in the background.
   *
   * @return the failure, empty when it is open or not retrying
   */
  Optional<DatabaseOpenException> retrying();
}
