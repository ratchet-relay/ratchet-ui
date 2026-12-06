package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.exception.StoreException;
import com.ratchetrelay.ui.model.setup.DatabaseConfig;
import com.ratchetrelay.ui.model.setup.DatabaseKind;
import com.ratchetrelay.ui.model.setup.DatabaseProbe;
import java.util.function.Supplier;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The UI's database. Not opened by Spring at start: there may be none until setup step 3. Opened at
 * start when the bootstrap names one, or when step 3 completes; then the Flyway migrations run.
 */
public interface Database {

    /**
     * Whether the database is open.
     *
     * @return true once {@link #open(DatabaseConfig)} succeeded
     */
    boolean isOpen();

    /**
     * The kind of the open database.
     *
     * @return the kind
     * @throws IllegalStateException when not open
     */
    DatabaseKind kind();

    /**
     * The JDBC client over the pool.
     *
     * @return the client
     * @throws IllegalStateException when not open
     */
    JdbcClient jdbc();

    /**
     * Runs work in one transaction: every {@link #jdbc()} call in it commits together, or none does
     * when it throws.
     *
     * @param work the work
     * @param <T> what it returns
     * @return what the work returned
     * @throws IllegalStateException when not open
     */
    <T> T inTransaction(Supplier<T> work);

    /**
     * Opens the pool and runs the migrations. Once only.
     *
     * @param config where the database is
     * @throws IllegalStateException when already open
     * @throws StoreException when it cannot be opened or migrated
     */
    void open(DatabaseConfig config);

    /**
     * Connects once and reports what it found; changes nothing. PostgreSQL: the user must be able
     * to create tables.
     *
     * @param config where the database is
     * @return the result
     */
    DatabaseProbe probe(DatabaseConfig config);
}
