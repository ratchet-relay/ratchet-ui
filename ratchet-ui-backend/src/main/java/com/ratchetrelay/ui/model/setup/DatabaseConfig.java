package com.ratchetrelay.ui.model.setup;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * The PostgreSQL database: URL, user, password. The password never shows in {@link #toString()}.
 */
public final class DatabaseConfig {

    /** A password in the URL's parameters ({@code password}, {@code sslpassword}), any case. */
    private static final Pattern PASSWORD_IN_URL =
            Pattern.compile("[?&;][a-z]*password=", Pattern.CASE_INSENSITIVE);

    private final String url;
    private final String username;
    private final String password;

    private DatabaseConfig(String url, String username, String password) {
        this.url = url;
        this.username = username;
        this.password = password;
    }

    /**
     * A PostgreSQL database.
     *
     * @param url {@code jdbc:postgresql://host:port/database}
     * @param username the user
     * @param password the password, may be empty or null
     * @return the config
     * @throws IllegalArgumentException for another URL scheme, a password in the URL, or no user
     */
    public static DatabaseConfig of(String url, String username, String password) {
        if (url == null || !url.startsWith("jdbc:postgresql://")) {
            throw new IllegalArgumentException("a PostgreSQL URL starts with jdbc:postgresql://");
        }

        if (PASSWORD_IN_URL.matcher(url).find()) {
            throw new IllegalArgumentException(
                    "give the password in RATCHET_UI_DB_PASSWORD, not in the URL (the URL is"
                            + " logged and shown)");
        }

        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("a PostgreSQL user is needed");
        }

        return new DatabaseConfig(url, username, password == null ? "" : password);
    }

    /**
     * @return the JDBC URL
     */
    public String url() {
        return url;
    }

    /**
     * @return the user
     */
    public String username() {
        return username;
    }

    /**
     * @return the password, may be empty
     */
    public String password() {
        return password;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }

        if (!(o instanceof DatabaseConfig other)) {
            return false;
        }

        return url.equals(other.url)
                && username.equals(other.username)
                && password.equals(other.password);
    }

    @Override
    public int hashCode() {
        return Objects.hash(url, username);
    }

    @Override
    public String toString() {
        return "DatabaseConfig{url=" + url + ", username=" + username + "}";
    }
}
