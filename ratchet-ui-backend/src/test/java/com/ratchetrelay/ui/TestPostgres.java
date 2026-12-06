package com.ratchetrelay.ui;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The PostgreSQL server of the tests: one embedded server (real binaries, no Docker) per test JVM,
 * started at first use and stopped when the JVM ends; or the server named by {@code
 * -Dratchet.ui.test.postgres.url=jdbc:postgresql://host:port/postgres} with {@code .username} and
 * {@code .password}, whose user must be able to create databases. Each installation of the UI under
 * test gets a database of its own ({@link #newDatabase()}).
 */
public final class TestPostgres {

    private static final AtomicInteger DATABASES = new AtomicInteger();
    private static final Object LOCK = new Object();

    private static String adminUrl;
    private static String username;
    private static String password;

    private TestPostgres() {}

    /**
     * Makes a new, empty database.
     *
     * @return its JDBC URL
     */
    public static String newDatabase() {
        String admin = adminUrl();
        String name =
                "ratchet_ui_test_"
                        + ProcessHandle.current().pid()
                        + "_"
                        + DATABASES.incrementAndGet();

        try (Connection c = DriverManager.getConnection(admin, username, password);
                Statement s = c.createStatement()) {
            s.execute("CREATE DATABASE " + name);
        } catch (SQLException e) {
            throw new IllegalStateException("cannot make the test database " + name, e);
        }

        return admin.substring(0, admin.lastIndexOf('/') + 1) + name;
    }

    /**
     * @return the user of every test database
     */
    public static String username() {
        adminUrl();
        return username;
    }

    /**
     * @return that user's password, may be empty
     */
    public static String password() {
        adminUrl();
        return password;
    }

    private static String adminUrl() {
        synchronized (LOCK) {
            if (adminUrl != null) {
                return adminUrl;
            }

            String external = System.getProperty("ratchet.ui.test.postgres.url");

            if (external != null && !external.isBlank()) {
                adminUrl = external;
                username = System.getProperty("ratchet.ui.test.postgres.username", "postgres");
                password = System.getProperty("ratchet.ui.test.postgres.password", "");
                return adminUrl;
            }

            EmbeddedPostgres embedded;

            try {
                embedded = EmbeddedPostgres.builder().start();
            } catch (IOException e) {
                throw new UncheckedIOException("cannot start the embedded PostgreSQL", e);
            }

            Runtime.getRuntime()
                    .addShutdownHook(
                            new Thread(() -> {
                                try {
                                    embedded.close();
                                } catch (IOException e) {
                                    // The JVM is ending: nothing more to do.
                                }
                            }));
            adminUrl = embedded.getJdbcUrl("postgres", "postgres");
            username = "postgres";
            password = "";
            return adminUrl;
        }
    }
}
