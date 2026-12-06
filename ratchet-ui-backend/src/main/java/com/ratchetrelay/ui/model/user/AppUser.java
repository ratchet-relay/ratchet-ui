package com.ratchetrelay.ui.model.user;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** A user of the UI. */
public final class AppUser {

    private final long id;
    private final String displayName;
    private final String email;
    private final boolean emailVerified;
    private final UserState state;
    private final Instant createdAt;
    private final Long approvedBy;
    private final Instant approvedAt;
    private final Instant lastSignInAt;
    private final int sessionVersion;

    private AppUser(Builder b) {
        this.id = b.id;
        this.displayName = Objects.requireNonNull(b.displayName, "displayName");
        this.email = b.email;
        this.emailVerified = b.email != null && b.emailVerified;
        this.state = Objects.requireNonNull(b.state, "state");
        this.createdAt = Objects.requireNonNull(b.createdAt, "createdAt");
        this.approvedBy = b.approvedBy;
        this.approvedAt = b.approvedAt;
        this.lastSignInAt = b.lastSignInAt;
        this.sessionVersion = b.sessionVersion;
    }

    /**
     * Starts a user.
     *
     * @param id the stored id
     * @param displayName the name shown
     * @param state the state
     * @return a builder
     */
    public static Builder builder(long id, String displayName, UserState state) {
        return new Builder(id, displayName, state);
    }

    /**
     * @return the stored id
     */
    public long id() {
        return id;
    }

    /**
     * @return the name shown
     */
    public String displayName() {
        return displayName;
    }

    /**
     * @return the e-mail, lower case; empty for local accounts and providers that gave none
     */
    public Optional<String> email() {
        return Optional.ofNullable(email);
    }

    /**
     * @return whether a provider vouched for the e-mail
     */
    public boolean emailVerified() {
        return emailVerified;
    }

    /**
     * @return the state
     */
    public UserState state() {
        return state;
    }

    /**
     * @return when the user was made
     */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * @return the admin who approved the user
     */
    public Optional<Long> approvedBy() {
        return Optional.ofNullable(approvedBy);
    }

    /**
     * @return when the user was approved
     */
    public Optional<Instant> approvedAt() {
        return Optional.ofNullable(approvedAt);
    }

    /**
     * @return the last sign-in
     */
    public Optional<Instant> lastSignInAt() {
        return Optional.ofNullable(lastSignInAt);
    }

    /**
     * @return the version its sessions must have signed in under: raised to end them all
     */
    public int sessionVersion() {
        return sessionVersion;
    }

    @Override
    public String toString() {
        return "AppUser{" + id + " " + state.id() + "}";
    }

    /** Builds an {@link AppUser}. */
    public static final class Builder {

        private final long id;
        private final String displayName;
        private final UserState state;
        private String email;
        private boolean emailVerified;
        private Instant createdAt;
        private Long approvedBy;
        private Instant approvedAt;
        private Instant lastSignInAt;
        private int sessionVersion;

        private Builder(long id, String displayName, UserState state) {
            this.id = id;
            this.displayName = displayName;
            this.state = state;
        }

        /**
         * @param value the e-mail, lower case, or null
         * @param verified whether a provider vouched for it
         * @return this builder
         */
        public Builder email(String value, boolean verified) {
            this.email = value;
            this.emailVerified = verified;
            return this;
        }

        /**
         * @param value when the user was made
         * @return this builder
         */
        public Builder createdAt(Instant value) {
            this.createdAt = value;
            return this;
        }

        /**
         * @param by the admin who approved
         * @param at when
         * @return this builder
         */
        public Builder approved(Long by, Instant at) {
            this.approvedBy = by;
            this.approvedAt = at;
            return this;
        }

        /**
         * @param value the last sign-in
         * @return this builder
         */
        public Builder lastSignInAt(Instant value) {
            this.lastSignInAt = value;
            return this;
        }

        /**
         * @param value the session version
         * @return this builder
         */
        public Builder sessionVersion(int value) {
            this.sessionVersion = value;
            return this;
        }

        /**
         * @return the user
         */
        public AppUser build() {
            return new AppUser(this);
        }
    }
}
