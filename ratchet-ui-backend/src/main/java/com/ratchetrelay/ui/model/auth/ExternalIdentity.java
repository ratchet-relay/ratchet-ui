package com.ratchetrelay.ui.model.auth;

import com.ratchetrelay.ui.support.LocalAccountRules;
import java.util.Objects;
import java.util.Optional;

/**
 * Who an OIDC provider or GitHub says signed in. {@code provider} + {@code subject} is the
 * identity; the e-mail counts only when verified (OIDC {@code email_verified}, the method's
 * "verifies e-mail" switch, GitHub's verified primary).
 */
public final class ExternalIdentity {

    private final String method;
    private final String provider;
    private final String subject;
    private final String email;
    private final boolean emailVerified;
    private final String displayName;

    private ExternalIdentity(Builder b) {
        this.method = Objects.requireNonNull(b.method, "method");
        this.provider = Objects.requireNonNull(b.provider, "provider");
        this.subject = Objects.requireNonNull(b.subject, "subject");
        this.email = LocalAccountRules.normalizeEmail(b.email).orElse(null);
        this.emailVerified = this.email != null && b.emailVerified;
        this.displayName = b.displayName;
    }

    /**
     * Starts an identity.
     *
     * @param method the login method's slug
     * @param provider the namespace: an OIDC issuer, or GitHub's API address
     * @param subject the provider's stable id of the user
     * @return a builder
     */
    public static Builder builder(String method, String provider, String subject) {
        return new Builder(method, provider, subject);
    }

    /**
     * @return the login method's slug
     */
    public String method() {
        return method;
    }

    /**
     * @return the namespace of the subject
     */
    public String provider() {
        return provider;
    }

    /**
     * @return the provider's id of the user
     */
    public String subject() {
        return subject;
    }

    /**
     * @return the e-mail, lower case; empty when none or not a usable address
     */
    public Optional<String> email() {
        return Optional.ofNullable(email);
    }

    /**
     * @return whether the e-mail is verified
     */
    public boolean emailVerified() {
        return emailVerified;
    }

    /**
     * @return the name the provider gives, if any
     */
    public Optional<String> displayName() {
        return Optional.ofNullable(displayName).map(String::strip).filter(s -> !s.isEmpty());
    }

    @Override
    public String toString() {
        return "ExternalIdentity{"
                + method
                + " "
                + subject
                + (emailVerified ? " verified" : "")
                + "}";
    }

    /** Builds an {@link ExternalIdentity}. */
    public static final class Builder {

        private final String method;
        private final String provider;
        private final String subject;
        private String email;
        private boolean emailVerified;
        private String displayName;

        private Builder(String method, String provider, String subject) {
            this.method = method;
            this.provider = provider;
            this.subject = subject;
        }

        /**
         * @param value the e-mail, or null
         * @param verified whether it is verified
         * @return this builder
         */
        public Builder email(String value, boolean verified) {
            this.email = value;
            this.emailVerified = verified;
            return this;
        }

        /**
         * @param value the name the provider gives, or null
         * @return this builder
         */
        public Builder displayName(String value) {
            this.displayName = value;
            return this;
        }

        /**
         * @return the identity
         */
        public ExternalIdentity build() {
            return new ExternalIdentity(this);
        }
    }
}
