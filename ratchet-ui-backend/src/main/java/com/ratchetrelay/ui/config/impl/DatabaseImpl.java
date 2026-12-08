package com.ratchetrelay.ui.config.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.event.DatabaseOpenedEvent;
import com.ratchetrelay.ui.exception.ConfigFileException;
import com.ratchetrelay.ui.exception.DatabaseClosedException;
import com.ratchetrelay.ui.exception.DatabaseOpenException;
import com.ratchetrelay.ui.exception.DatabaseOpenException.Reason;
import com.ratchetrelay.ui.model.setup.DatabaseConfig;
import com.ratchetrelay.ui.model.setup.DatabaseServer;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The {@link Database} over a Hikari pool, opened once. Its JDBC client works from the open on (the
 * listeners of the opened event use it), {@link #isOpen()} only once they ran. Closed with the
 * application context.
 */
public final class DatabaseImpl implements Database, AutoCloseable {

  /** The oldest PostgreSQL major version the UI runs on. */
  static final int OLDEST_POSTGRESQL = 14;

  private static final Logger LOG = LoggerFactory.getLogger(DatabaseImpl.class);
  private static final long CONNECT_TIMEOUT_MILLIS = 10_000;

  private static final String CAN_CREATE =
      """
      SELECT coalesce(has_schema_privilege(current_schema(), 'CREATE'), false)
      """;

  private final ApplicationEventPublisher events;
  private final ReentrantLock lock = new ReentrantLock();

  private volatile Pool pool;
  // Open for the rest of the app only once the listeners ran: they make the install row.
  private volatile boolean ready;
  private volatile DatabaseOpenException retrying;
  private ScheduledExecutorService retries;

  /**
   * A closed database.
   *
   * @param events where the opened event goes
   */
  public DatabaseImpl(ApplicationEventPublisher events) {
    this.events = events;
  }

  @Override
  public JdbcClient jdbc() {
    return current().jdbc;
  }

  @Override
  public <T> T inTransaction(Supplier<T> work) {
    return current().transactions.execute(status -> work.get());
  }

  @Override
  public DatabaseServer server() {
    return current().server;
  }

  @Override
  public boolean isOpen() {
    return ready;
  }

  @Override
  public DatabaseServer open(DatabaseConfig config) {
    lock.lock();

    try {
      if (pool != null) {
        throw new IllegalStateException("the database is open already");
      }

      Pool opened = Pool.open(config);
      pool = opened;

      try {
        events.publishEvent(new DatabaseOpenedEvent(opened.server));
      } catch (ConfigFileException e) {
        // Settings that cannot work together (a listener's check): at start this stops the start,
        // the reason in the log; met on a later retry, it is logged and the UI stays blocked.
        pool = null;
        opened.close();
        throw e;
      } catch (RuntimeException e) {
        pool = null;
        opened.close();
        throw new DatabaseOpenException(Reason.DATABASE_ERROR, e.getMessage(), e);
      }

      retrying = null;
      ready = true;
      LOG.info("Database open: {}", opened.server);
      return opened.server;
    } finally {
      lock.unlock();
    }
  }

  @Override
  public Optional<DatabaseOpenException> openOrRetry(DatabaseConfig config, Duration every) {
    try {
      open(config);
      return Optional.empty();
    } catch (DatabaseOpenException e) {
      failed(config, e);
      startRetries(config, every);
      return Optional.of(e);
    }
  }

  @Override
  public Optional<DatabaseOpenException> retrying() {
    return ready ? Optional.empty() : Optional.ofNullable(retrying);
  }

  /** Stops the retries and closes the pool. */
  @Override
  public void close() {
    lock.lock();

    try {
      if (retries != null) {
        retries.shutdownNow();
      }

      if (pool != null) {
        pool.close();
      }
    } finally {
      lock.unlock();
    }
  }

  private void startRetries(DatabaseConfig config, Duration every) {
    lock.lock();

    try {
      if (retries == null) {
        retries =
            Executors.newSingleThreadScheduledExecutor(
                Thread.ofVirtual().name("database-retry").factory());
        long millis = every.toMillis();
        retries.scheduleWithFixedDelay(() -> retry(config), millis, millis, TimeUnit.MILLISECONDS);
      }
    } finally {
      lock.unlock();
    }
  }

  private void retry(DatabaseConfig config) {
    if (ready) {
      retries.shutdown();
      return;
    }

    try {
      open(config);
      retries.shutdown();
    } catch (DatabaseOpenException e) {
      failed(config, e);
    } catch (RuntimeException e) {
      failed(config, new DatabaseOpenException(Reason.DATABASE_ERROR, e.getMessage(), e));
    }
  }

  /** Logs a failure when it differs from the last one (a retry every few seconds stays quiet). */
  private void failed(DatabaseConfig config, DatabaseOpenException e) {
    DatabaseOpenException last = retrying;
    retrying = e;

    if (last == null
        || last.reason() != e.reason()
        || !Objects.equals(last.getMessage(), e.getMessage())) {
      LOG.warn(
          "The database {} cannot be opened ({}): {}. Trying again until it opens.",
          config,
          e.reason(),
          e.getMessage());
    }
  }

  private Pool current() {
    Pool p = pool;

    if (p == null) {
      throw new DatabaseClosedException();
    }

    return p;
  }

  /**
   * Why a connection failed, from the SQL state or the network error in its causes.
   *
   * @param e what the driver threw
   * @return the reason
   */
  static Reason reason(Throwable e) {
    for (Throwable t = e; t != null; t = t.getCause()) {
      if (t instanceof UnknownHostException
          || t instanceof ConnectException
          || t instanceof NoRouteToHostException
          || t instanceof SocketTimeoutException) {
        return Reason.DATABASE_UNREACHABLE;
      }

      if (t instanceof SQLException sql && sql.getSQLState() != null) {
        Reason byState = byState(sql.getSQLState());

        if (byState != null) {
          return byState;
        }
      }
    }

    return Reason.DATABASE_ERROR;
  }

  private static Reason byState(String state) {
    if (state.equals("28P01") || state.equals("28000")) {
      return Reason.DATABASE_AUTH_FAILED;
    }

    if (state.equals("3D000")) {
      return Reason.DATABASE_NOT_FOUND;
    }

    return state.startsWith("08") ? Reason.DATABASE_UNREACHABLE : null;
  }

  private static String rootMessage(Throwable e) {
    Throwable t = e;

    while (t.getCause() != null) {
      t = t.getCause();
    }

    return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
  }

  /** An open pool and what goes with it. */
  private static final class Pool {

    private final HikariDataSource dataSource;
    private final DatabaseServer server;
    private final JdbcClient jdbc;
    private final TransactionTemplate transactions;

    private Pool(HikariDataSource dataSource, DatabaseServer server) {
      this.dataSource = dataSource;
      this.server = server;
      this.jdbc = JdbcClient.create(dataSource);
      this.transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }

    static Pool open(DatabaseConfig config) {
      HikariDataSource dataSource;

      try {
        dataSource = new HikariDataSource(hikari(config));
      } catch (RuntimeException e) {
        throw new DatabaseOpenException(
            reason(e), "cannot connect to " + config + ": " + rootMessage(e), e);
      }

      try {
        DatabaseServer server = server(dataSource);
        migrate(dataSource, config);
        return new Pool(dataSource, server);
      } catch (RuntimeException e) {
        dataSource.close();
        throw e;
      }
    }

    void close() {
      dataSource.close();
    }

    private static void migrate(HikariDataSource dataSource, DatabaseConfig config) {
      Flyway flyway =
          Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load();

      try {
        if (flyway.info().pending().length > 0 && !canCreate(dataSource)) {
          throw new DatabaseOpenException(
              Reason.CANNOT_CREATE_TABLES,
              "the user "
                  + config.username()
                  + " cannot create tables in the schema (GRANT CREATE ON SCHEMA ... TO it),"
                  + " and the migrations need to",
              null);
        }

        flyway.migrate();
      } catch (FlywayException e) {
        throw new DatabaseOpenException(
            Reason.MIGRATION_FAILED,
            "the database migrations failed on " + config + ": " + rootMessage(e),
            e);
      }
    }

    private static boolean canCreate(HikariDataSource dataSource) {
      return Boolean.TRUE.equals(
          JdbcClient.create(dataSource).sql(CAN_CREATE).query(Boolean.class).single());
    }

    private static DatabaseServer server(HikariDataSource dataSource) {
      try (Connection connection = dataSource.getConnection()) {
        DatabaseMetaData meta = connection.getMetaData();
        String version = meta.getDatabaseProductVersion();

        if (meta.getDatabaseMajorVersion() < OLDEST_POSTGRESQL) {
          throw new DatabaseOpenException(
              Reason.DATABASE_TOO_OLD,
              "PostgreSQL " + version + " is too old: " + OLDEST_POSTGRESQL + " or later is needed",
              null);
        }

        return new DatabaseServer(
            meta.getDatabaseProductName(), version, connection.getCatalog(), meta.getUserName());
      } catch (SQLException e) {
        throw new DatabaseOpenException(
            reason(e), "cannot read the database server's version: " + rootMessage(e), e);
      }
    }

    private static HikariConfig hikari(DatabaseConfig config) {
      HikariConfig hikari = new HikariConfig();
      hikari.setPoolName("ratchet-ui");
      hikari.setJdbcUrl(config.url());
      hikari.setUsername(config.username());
      hikari.setPassword(config.password());
      hikari.setMaximumPoolSize(10);
      hikari.setConnectionTimeout(CONNECT_TIMEOUT_MILLIS);
      // Fail at once when the first connection cannot be made: the open then fails with why.
      hikari.setInitializationFailTimeout(1);
      return hikari;
    }
  }
}
