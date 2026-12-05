package com.ratchetrelay.ui.store;

import com.ratchetrelay.ui.PrivateFiles;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The {@link Database} over a Hikari pool. Closed with the application context. */
public final class PooledDatabase implements Database, AutoCloseable {

    private static final int PROBE_TIMEOUT_SECONDS = 5;
    private static final int OLDEST_POSTGRESQL = 14;
    private static final String SQLITE_PREFIX = "jdbc:sqlite:";

    private volatile HikariDataSource pool;
    private volatile DatabaseKind kind;
    private volatile JdbcClient jdbc;

    @Override
    public boolean isOpen() {
        return pool != null;
    }

    @Override
    public DatabaseKind kind() {
        requireOpen();
        return kind;
    }

    @Override
    public JdbcClient jdbc() {
        requireOpen();
        return jdbc;
    }

    @Override
    public synchronized void open(DatabaseConfig config) {
        if (pool != null) {
            throw new IllegalStateException("the database is already open");
        }
        if (config.kind() == DatabaseKind.SQLITE) {
            createPrivately(config);
        }
        HikariDataSource dataSource = new HikariDataSource(hikari(config));
        try {
            Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration/common", "classpath:db/migration/" + config.kind().id())
                .load()
                .migrate();
        } catch (FlywayException e) {
            dataSource.close();
            throw new StoreException("the database migrations failed on " + config, e);
        } catch (RuntimeException e) {
            dataSource.close();
            throw new StoreException("cannot open " + config, e);
        }
        this.kind = config.kind();
        this.jdbc = JdbcClient.create(dataSource);
        this.pool = dataSource;
    }

    @Override
    public DatabaseProbe probe(DatabaseConfig config) {
        Properties properties = new Properties();
        config.username().ifPresent(u -> properties.setProperty("user", u));
        config.password().ifPresent(p -> properties.setProperty("password", p));
        if (config.kind() == DatabaseKind.POSTGRESQL) {
            properties.setProperty("connectTimeout", Integer.toString(PROBE_TIMEOUT_SECONDS));
            properties.setProperty("loginTimeout", Integer.toString(PROBE_TIMEOUT_SECONDS));
        }
        String url = config.kind() == DatabaseKind.SQLITE ? "jdbc:sqlite::memory:" : config.url();
        try (Connection connection = DriverManager.getConnection(url, properties)) {
            DatabaseMetaData meta = connection.getMetaData();
            String product = meta.getDatabaseProductName();
            String version = meta.getDatabaseProductVersion();
            if (config.kind() == DatabaseKind.POSTGRESQL) {
                if (meta.getDatabaseMajorVersion() < OLDEST_POSTGRESQL) {
                    return DatabaseProbe.failed("PostgreSQL " + version + " is too old: " + OLDEST_POSTGRESQL
                        + " or later is needed");
                }
                String denied = canCreateTables(connection);
                if (denied != null) {
                    return DatabaseProbe.failed("the user cannot create tables: " + denied);
                }
            }
            return DatabaseProbe.ok(product, version);
        } catch (SQLException e) {
            return DatabaseProbe.failed(e.getMessage());
        }
    }

    /** Closes the pool. */
    @Override
    public synchronized void close() {
        HikariDataSource p = pool;
        pool = null;
        if (p != null) {
            p.close();
        }
    }

    /** A new SQLite file is made with mode 0600 first; SQLite gives its -wal and -shm files the same mode. */
    private static void createPrivately(DatabaseConfig config) {
        Path file = Path.of(config.url().substring(SQLITE_PREFIX.length()));
        if (!Files.exists(file)) {
            PrivateFiles.createNew(file, new byte[0]);
        }
    }

    private static String canCreateTables(Connection connection) throws SQLException {
        boolean autoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE ratchet_ui_probe (id INTEGER)");
            return null;
        } catch (SQLException e) {
            return e.getMessage();
        } finally {
            connection.rollback();
            connection.setAutoCommit(autoCommit);
        }
    }

    private static HikariConfig hikari(DatabaseConfig config) {
        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("ratchet-ui");
        hikari.setJdbcUrl(config.url());
        config.username().ifPresent(hikari::setUsername);
        config.password().ifPresent(hikari::setPassword);
        if (config.kind() == DatabaseKind.SQLITE) {
            // SQLite serializes writers; WAL lets readers run beside one, busy_timeout makes a writer wait.
            hikari.setMaximumPoolSize(4);
            hikari.addDataSourceProperty("journal_mode", "WAL");
            hikari.addDataSourceProperty("foreign_keys", "true");
            hikari.addDataSourceProperty("busy_timeout", "5000");
        } else {
            hikari.setMaximumPoolSize(10);
        }
        return hikari;
    }

    private void requireOpen() {
        if (pool == null) {
            throw new IllegalStateException("the database is not open yet (setup step 3)");
        }
    }
}
