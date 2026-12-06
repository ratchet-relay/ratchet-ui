package com.ratchetrelay.ui.config.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.exception.StoreException;
import com.ratchetrelay.ui.model.setup.DatabaseConfig;
import com.ratchetrelay.ui.model.setup.DatabaseServer;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.pool.HikariPool;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.function.Supplier;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The {@link Database} over a Hikari pool. Closed with the application context. */
public final class DatabaseImpl implements Database, AutoCloseable {

    /** The oldest PostgreSQL major version the UI runs on. */
    static final int OLDEST_POSTGRESQL = 14;

    private static final long CONNECT_TIMEOUT_MILLIS = 10_000;

    private final HikariDataSource pool;
    private final DatabaseServer server;
    private final JdbcClient jdbc;
    private final TransactionTemplate transactions;

    private DatabaseImpl(HikariDataSource pool, DatabaseServer server) {
        this.pool = pool;
        this.server = server;
        this.jdbc = JdbcClient.create(pool);
        this.transactions = new TransactionTemplate(new DataSourceTransactionManager(pool));
    }

    /**
     * Opens the pool, checks the server's version, and runs the migrations.
     *
     * @param config where the database is
     * @return the open database
     * @throws StoreException when it cannot be reached, is too old, or a migration fails (the
     *     message never holds the password)
     */
    public static DatabaseImpl open(DatabaseConfig config) {
        HikariDataSource dataSource;

        try {
            dataSource = new HikariDataSource(hikari(config));
        } catch (HikariPool.PoolInitializationException e) {
            throw new StoreException("cannot connect to " + config + ": " + rootMessage(e), e);
        }

        try {
            DatabaseServer server = server(dataSource);
            Flyway.configure()
                    .dataSource(dataSource)
                    .locations("classpath:db/migration")
                    .load()
                    .migrate();
            return new DatabaseImpl(dataSource, server);
        } catch (FlywayException e) {
            dataSource.close();
            throw new StoreException("the database migrations failed on " + config, e);
        } catch (RuntimeException e) {
            dataSource.close();
            throw e;
        }
    }

    @Override
    public JdbcClient jdbc() {
        return jdbc;
    }

    @Override
    public <T> T inTransaction(Supplier<T> work) {
        return transactions.execute(status -> work.get());
    }

    @Override
    public DatabaseServer server() {
        return server;
    }

    /** Closes the pool. */
    @Override
    public void close() {
        pool.close();
    }

    private static DatabaseServer server(HikariDataSource dataSource) {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData meta = connection.getMetaData();
            String version = meta.getDatabaseProductVersion();

            if (meta.getDatabaseMajorVersion() < OLDEST_POSTGRESQL) {
                throw new StoreException(
                        "PostgreSQL "
                                + version
                                + " is too old: "
                                + OLDEST_POSTGRESQL
                                + " or later is needed");
            }

            return new DatabaseServer(
                    meta.getDatabaseProductName(),
                    version,
                    connection.getCatalog(),
                    meta.getUserName());
        } catch (SQLException e) {
            throw new StoreException("cannot read the database server's version", e);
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
        // Fail at once when the first connection cannot be made: the start then stops.
        hikari.setInitializationFailTimeout(1);
        return hikari;
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;

        while (t.getCause() != null) {
            t = t.getCause();
        }

        return t.getMessage();
    }
}
