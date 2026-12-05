package com.ratchetrelay.ui.store;

import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/** Where the database is and how to log in. The password never shows in {@link #toString()}. */
public final class DatabaseConfig {

    private final DatabaseKind kind;
    private final String url;
    private final String username;
    private final String password;

    private DatabaseConfig(DatabaseKind kind, String url, String username, String password) {
        this.kind = kind;
        this.url = url;
        this.username = username;
        this.password = password;
    }

    /**
     * SQLite in a file.
     *
     * @param file the database file
     * @return the config
     */
    public static DatabaseConfig sqlite(Path file) {
        return new DatabaseConfig(DatabaseKind.SQLITE, "jdbc:sqlite:" + file.toAbsolutePath(), null, null);
    }

    /**
     * PostgreSQL.
     *
     * @param url      {@code jdbc:postgresql://host:port/database}
     * @param username the user
     * @param password the password, may be empty
     * @return the config
     * @throws IllegalArgumentException for another URL scheme or no user
     */
    public static DatabaseConfig postgresql(String url, String username, String password) {
        if (url == null || !url.startsWith("jdbc:postgresql://")) {
            throw new IllegalArgumentException("a PostgreSQL URL starts with jdbc:postgresql://");
        }
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("a PostgreSQL user is needed");
        }
        return new DatabaseConfig(DatabaseKind.POSTGRESQL, url, username, password == null ? "" : password);
    }

    /** @return the kind */
    public DatabaseKind kind() {
        return kind;
    }

    /** @return the JDBC URL */
    public String url() {
        return url;
    }

    /** @return the user, empty for SQLite */
    public Optional<String> username() {
        return Optional.ofNullable(username);
    }

    /** @return the password, empty for SQLite */
    public Optional<String> password() {
        return Optional.ofNullable(password);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof DatabaseConfig other)) {
            return false;
        }
        return kind == other.kind && url.equals(other.url) && Objects.equals(username, other.username)
            && Objects.equals(password, other.password);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, url, username);
    }

    @Override
    public String toString() {
        return "DatabaseConfig{kind=" + kind.id() + ", url=" + url
            + (username == null ? "" : ", username=" + username) + "}";
    }
}
