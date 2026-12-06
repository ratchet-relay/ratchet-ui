package com.ratchetrelay.ui.model.user;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** A sign-in identity of a user at an OIDC provider or GitHub. */
public final class UserLogin {

    private final long userId;
    private final String method;
    private final String provider;
    private final String subject;
    private final Instant createdAt;
    private final Instant lastUsedAt;

    private UserLogin(Builder b) {
        this.userId = b.userId;
        this.method = Objects.requireNonNull(b.method, "method");
        this.provider = Objects.requireNonNull(b.provider, "provider");
        this.subject = Objects.requireNonNull(b.subject, "subject");
        this.createdAt = Objects.requireNonNull(b.createdAt, "createdAt");
        this.lastUsedAt = b.lastUsedAt;
    }

    /**
     * Starts a login.
     *
     * @param userId its user
     * @param method the login method's slug
     * @param provider the identity's namespace: an OIDC issuer, or GitHub's API address
     * @param subject the provider's stable id of the user
     * @return a builder
     */
    public static Builder builder(long userId, String method, String provider, String subject) {
        return new Builder(userId, method, provider, subject);
    }

    /**
     * @return its user
     */
    public long userId() {
        return userId;
    }

    /**
     * @return the login method's slug
     */
    public String method() {
        return method;
    }

    /**
     * @return the identity's namespace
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
     * @return when it was added
     */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * @return when it was last used to sign in
     */
    public Optional<Instant> lastUsedAt() {
        return Optional.ofNullable(lastUsedAt);
    }

    @Override
    public String toString() {
        return "UserLogin{user " + userId + ", " + method + "}";
    }

    /** Builds a {@link UserLogin}. */
    public static final class Builder {

        private final long userId;
        private final String method;
        private final String provider;
        private final String subject;
        private Instant createdAt;
        private Instant lastUsedAt;

        private Builder(long userId, String method, String provider, String subject) {
            this.userId = userId;
            this.method = method;
            this.provider = provider;
            this.subject = subject;
        }

        /**
         * @param value when it was added
         * @return this builder
         */
        public Builder createdAt(Instant value) {
            this.createdAt = value;
            return this;
        }

        /**
         * @param value when it was last used
         * @return this builder
         */
        public Builder lastUsedAt(Instant value) {
            this.lastUsedAt = value;
            return this;
        }

        /**
         * @return the login
         */
        public UserLogin build() {
            return new UserLogin(this);
        }
    }
}
