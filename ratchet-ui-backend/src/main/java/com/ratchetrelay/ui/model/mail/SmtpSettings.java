package com.ratchetrelay.ui.model.mail;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Where mail goes out: the SMTP server, how it is reached, the sign-in, the from address. Checked
 * when built. {@link #toString()} never shows the password.
 */
public final class SmtpSettings {

    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "::1", "[::1]");

    private final String host;
    private final int port;
    private final SmtpSecurity security;
    private final String userName;
    private final String password;
    private final String from;

    private SmtpSettings(Builder b) {
        if (b.host == null || b.host.isBlank()) {
            throw new IllegalArgumentException("host is needed");
        }

        this.host = b.host.strip().toLowerCase(Locale.ROOT);

        if (this.host.length() > 253
                || this.host.chars().anyMatch(c -> c <= ' ' || c == '/' || c == '@')) {
            throw new IllegalArgumentException("host is not a host name or address");
        }

        this.security = b.security == null ? SmtpSecurity.STARTTLS : b.security;

        if (security == SmtpSecurity.NONE && !LOCAL_HOSTS.contains(host)) {
            throw new IllegalArgumentException(
                    "security none is only for a relay on this host (localhost); "
                            + "use starttls or tls");
        }

        this.port = b.port == null ? security.defaultPort() : b.port;

        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("port must be 1 to 65535");
        }

        boolean hasUser = b.userName != null && !b.userName.isBlank();
        boolean hasPassword = b.password != null && !b.password.isEmpty();

        if (hasUser != hasPassword) {
            throw new IllegalArgumentException(
                    "userName and password go together: give both or neither");
        }

        this.userName = hasUser ? b.userName.strip() : null;
        this.password = hasPassword ? b.password : null;
        this.from = checkFrom(b.from);
    }

    /**
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * A from address as stored: one address, a display name allowed ({@code Ratchet UI
     * <ui@example.com>}).
     *
     * @param from the address
     * @return it, trimmed
     * @throws IllegalArgumentException when it is not one valid address
     */
    static String checkFrom(String from) {
        if (from == null || from.isBlank()) {
            throw new IllegalArgumentException("from is needed: the address mails come from");
        }

        try {
            InternetAddress parsed = new InternetAddress(from.strip(), true);
            parsed.validate();

            if (parsed.isGroup() || !parsed.getAddress().contains("@")) {
                throw new IllegalArgumentException(
                        "from must be one address, such as Ratchet UI <ui@example.com>");
            }
        } catch (AddressException e) {
            throw new IllegalArgumentException(
                    "from is not a valid address, such as Ratchet UI <ui@example.com>");
        }

        return from.strip();
    }

    /**
     * @return the host, lower case
     */
    public String host() {
        return host;
    }

    /**
     * @return the port
     */
    public int port() {
        return port;
    }

    /**
     * @return how the connection is protected
     */
    public SmtpSecurity security() {
        return security;
    }

    /**
     * @return the user name to sign in with, empty for none
     */
    public Optional<String> userName() {
        return Optional.ofNullable(userName);
    }

    /**
     * @return the password; never logged, audited or answered
     */
    public Optional<String> password() {
        return Optional.ofNullable(password);
    }

    /**
     * @return the from address, as given
     */
    public String from() {
        return from;
    }

    /**
     * A builder holding these settings, to change some of them.
     *
     * @return the builder
     */
    public Builder toBuilder() {
        return new Builder()
                .host(host)
                .port(port)
                .security(security)
                .userName(userName)
                .password(password)
                .from(from);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof SmtpSettings s
                && s.host.equals(host)
                && s.port == port
                && s.security == security
                && Objects.equals(s.userName, userName)
                && Objects.equals(s.password, password)
                && s.from.equals(from);
    }

    @Override
    public int hashCode() {
        return Objects.hash(host, port, security, userName, from);
    }

    @Override
    public String toString() {
        return "SmtpSettings{"
                + host
                + ":"
                + port
                + " "
                + security.id()
                + ", user="
                + userName
                + ", password="
                + (password == null ? "none" : "(hidden)")
                + ", from="
                + from
                + "}";
    }

    /** Builds {@link SmtpSettings}. */
    public static final class Builder {

        private String host;
        private Integer port;
        private SmtpSecurity security;
        private String userName;
        private String password;
        private String from;

        private Builder() {}

        /**
         * @param value the host
         * @return this builder
         */
        public Builder host(String value) {
            this.host = value;
            return this;
        }

        /**
         * @param value the port, or null for the security's usual one
         * @return this builder
         */
        public Builder port(Integer value) {
            this.port = value;
            return this;
        }

        /**
         * @param value the security, or null for STARTTLS
         * @return this builder
         */
        public Builder security(SmtpSecurity value) {
            this.security = value;
            return this;
        }

        /**
         * @param value the user name, or null for no sign-in
         * @return this builder
         */
        public Builder userName(String value) {
            this.userName = value;
            return this;
        }

        /**
         * @param value the password, or null for no sign-in
         * @return this builder
         */
        public Builder password(String value) {
            this.password = value;
            return this;
        }

        /**
         * @param value the from address
         * @return this builder
         */
        public Builder from(String value) {
            this.from = value;
            return this;
        }

        /**
         * @return the settings
         * @throws IllegalArgumentException when they are not valid
         */
        public SmtpSettings build() {
            return new SmtpSettings(this);
        }

        @Override
        public String toString() {
            return "SmtpSettings.Builder{(hidden)}";
        }
    }
}
