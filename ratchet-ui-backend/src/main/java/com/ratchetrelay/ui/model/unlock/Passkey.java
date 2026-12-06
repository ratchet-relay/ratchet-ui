package com.ratchetrelay.ui.model.unlock;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * A passkey as stored: the WebAuthn credential (its id, COSE public key, counter, flags,
 * transports, and what the authenticator sent at registration), its label, its state, and the data
 * key wrapped under its PRF output (empty for a passkey without PRF, which only signs in). Binary
 * values are base64url text.
 */
public final class Passkey {

    private final long id;
    private final long userId;
    private final String credentialId;
    private final String publicKey;
    private final long signCount;
    private final boolean uvInitialized;
    private final boolean backupEligible;
    private final boolean backupState;
    private final Set<String> transports;
    private final String attestationObject;
    private final String clientData;
    private final String label;
    private final PasskeyState state;
    private final String wrappedKey;
    private final Instant createdAt;
    private final Instant lastUsedAt;

    private Passkey(Builder b) {
        this.id = b.id;
        this.userId = b.userId;
        this.credentialId = Objects.requireNonNull(b.credentialId, "credentialId");
        this.publicKey = Objects.requireNonNull(b.publicKey, "publicKey");
        this.signCount = b.signCount;
        this.uvInitialized = b.uvInitialized;
        this.backupEligible = b.backupEligible;
        this.backupState = b.backupState;
        this.transports = Set.copyOf(b.transports);
        this.attestationObject = b.attestationObject;
        this.clientData = b.clientData;
        this.label = Objects.requireNonNull(b.label, "label");
        this.state = Objects.requireNonNull(b.state, "state");
        this.wrappedKey = b.wrappedKey;
        this.createdAt = Objects.requireNonNull(b.createdAt, "createdAt");
        this.lastUsedAt = b.lastUsedAt;
    }

    /**
     * Starts a builder.
     *
     * @param userId the user
     * @param credentialId the credential id, base64url
     * @param publicKey the COSE public key, base64url
     * @return a builder
     */
    public static Builder builder(long userId, String credentialId, String publicKey) {
        return new Builder(userId, credentialId, publicKey);
    }

    /**
     * @return the stored id; 0 before it is stored
     */
    public long id() {
        return id;
    }

    /**
     * @return the user
     */
    public long userId() {
        return userId;
    }

    /**
     * @return the credential id, base64url
     */
    public String credentialId() {
        return credentialId;
    }

    /**
     * @return the COSE public key, base64url
     */
    public String publicKey() {
        return publicKey;
    }

    /**
     * @return the signature counter last seen
     */
    public long signCount() {
        return signCount;
    }

    /**
     * @return whether user verification was done at registration
     */
    public boolean uvInitialized() {
        return uvInitialized;
    }

    /**
     * @return whether the credential may be synced (backup eligible)
     */
    public boolean backupEligible() {
        return backupEligible;
    }

    /**
     * @return whether it is synced (backed up)
     */
    public boolean backupState() {
        return backupState;
    }

    /**
     * @return the transports the authenticator named, sorted
     */
    public Set<String> transports() {
        return transports;
    }

    /**
     * @return the attestation object of the registration, base64url
     */
    public Optional<String> attestationObject() {
        return Optional.ofNullable(attestationObject);
    }

    /**
     * @return the client data of the registration, base64url
     */
    public Optional<String> clientData() {
        return Optional.ofNullable(clientData);
    }

    /**
     * @return the label the user gave
     */
    public String label() {
        return label;
    }

    /**
     * @return where its enrollment stands
     */
    public PasskeyState state() {
        return state;
    }

    /**
     * @return the sealed, wrapped data key (base64), empty when it does not unlock
     */
    public Optional<String> wrappedKey() {
        return Optional.ofNullable(wrappedKey);
    }

    /**
     * @return whether it is ready and unlocks
     */
    public boolean unlocks() {
        return state == PasskeyState.READY && wrappedKey != null;
    }

    /**
     * @return when it was registered
     */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * @return when it was last used
     */
    public Optional<Instant> lastUsedAt() {
        return Optional.ofNullable(lastUsedAt);
    }

    @Override
    public String toString() {
        return "Passkey{"
                + id
                + " user "
                + userId
                + " "
                + state.id()
                + (unlocks() ? " unlocks" : "")
                + "}";
    }

    /** Builds a {@link Passkey}. */
    public static final class Builder {

        private long id;
        private final long userId;
        private final String credentialId;
        private final String publicKey;
        private long signCount;
        private boolean uvInitialized;
        private boolean backupEligible;
        private boolean backupState;
        private Set<String> transports = new TreeSet<>();
        private String attestationObject;
        private String clientData;
        private String label = "Passkey";
        private PasskeyState state = PasskeyState.PENDING;
        private String wrappedKey;
        private Instant createdAt = Instant.EPOCH;
        private Instant lastUsedAt;

        private Builder(long userId, String credentialId, String publicKey) {
            this.userId = userId;
            this.credentialId = credentialId;
            this.publicKey = publicKey;
        }

        /**
         * @param value the stored id @return this builder
         */
        public Builder id(long value) {
            this.id = value;
            return this;
        }

        /**
         * @param value the counter @return this builder
         */
        public Builder signCount(long value) {
            this.signCount = value;
            return this;
        }

        /**
         * @param value whether UV was done at registration @return this builder
         */
        public Builder uvInitialized(boolean value) {
            this.uvInitialized = value;
            return this;
        }

        /**
         * @param value backup eligible @return this builder
         */
        public Builder backupEligible(boolean value) {
            this.backupEligible = value;
            return this;
        }

        /**
         * @param value backed up @return this builder
         */
        public Builder backupState(boolean value) {
            this.backupState = value;
            return this;
        }

        /**
         * @param value the transports @return this builder
         */
        public Builder transports(Set<String> value) {
            this.transports = new TreeSet<>(value);
            return this;
        }

        /**
         * @param value the attestation object, base64url, or null @return this builder
         */
        public Builder attestationObject(String value) {
            this.attestationObject = value;
            return this;
        }

        /**
         * @param value the registration's client data, base64url, or null @return this builder
         */
        public Builder clientData(String value) {
            this.clientData = value;
            return this;
        }

        /**
         * @param value the label @return this builder
         */
        public Builder label(String value) {
            this.label = value;
            return this;
        }

        /**
         * @param value the state @return this builder
         */
        public Builder state(PasskeyState value) {
            this.state = value;
            return this;
        }

        /**
         * @param value the sealed wrapped data key (base64), or null @return this builder
         */
        public Builder wrappedKey(String value) {
            this.wrappedKey = value;
            return this;
        }

        /**
         * @param value when registered @return this builder
         */
        public Builder createdAt(Instant value) {
            this.createdAt = value;
            return this;
        }

        /**
         * @param value when last used, or null @return this builder
         */
        public Builder lastUsedAt(Instant value) {
            this.lastUsedAt = value;
            return this;
        }

        /**
         * @return the passkey
         */
        public Passkey build() {
            return new Passkey(this);
        }
    }
}
