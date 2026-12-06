package com.ratchetrelay.ui.model.mail;

import java.util.Locale;

/** How the connection to the SMTP server is protected. */
public enum SmtpSecurity {

    /**
     * STARTTLS, required: a server that does not offer it is refused (never a plain fallback). Port
     * 587.
     */
    STARTTLS(587),
    /** TLS from the first byte (implicit TLS). Port 465. */
    TLS(465),
    /** No TLS: only for a relay on this host (localhost). Port 25. */
    NONE(25);

    private final int defaultPort;

    SmtpSecurity(int defaultPort) {
        this.defaultPort = defaultPort;
    }

    /**
     * @return the usual port
     */
    public int defaultPort() {
        return defaultPort;
    }

    /**
     * @return the form in the API and the settings: {@code starttls}, {@code tls}, {@code none}
     */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * The security of an id.
     *
     * @param id {@code starttls}, {@code tls} or {@code none}
     * @return the security
     * @throws IllegalArgumentException for anything else
     */
    public static SmtpSecurity fromId(String id) {
        for (SmtpSecurity s : values()) {
            if (s.id().equals(id == null ? null : id.strip().toLowerCase(Locale.ROOT))) {
                return s;
            }
        }

        throw new IllegalArgumentException("security must be starttls, tls or none");
    }
}
