package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.model.setup.DatabaseServer;
import java.util.function.Supplier;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The UI's PostgreSQL database, opened at start (the Flyway migrations run then); the start stops
 * when it cannot be opened.
 */
public interface Database {

    /**
     * The JDBC client over the pool.
     *
     * @return the client
     */
    JdbcClient jdbc();

    /**
     * Runs work in one transaction: every {@link #jdbc()} call in it commits together, or none does
     * when it throws.
     *
     * @param work the work
     * @param <T> what it returns
     * @return what the work returned
     */
    <T> T inTransaction(Supplier<T> work);

    /**
     * What the start found: server, version, database, user.
     *
     * @return the server
     */
    DatabaseServer server();
}
