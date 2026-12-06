package com.ratchetrelay.ui.model.issuer;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * An issuer as stored: the UI's intermediate CA for one cluster in mode {@code issued}. A waiting
 * one has its key and CSR; an active one also the signed intermediate and the CAs above it. Never
 * holds the private key: its sealed form is read only where a session certificate is signed.
 */
public final class Issuer {

    private final long id;
    private final long clusterId;
    private final IssuerState state;
    private final IssuerKeyStore keyStore;
    private final String keyRef;
    private final String publicKeySha256;
    private final String csr;
    private final String certificate;
    private final String chain;
    private final String fingerprint;
    private final Instant notBefore;
    private final Instant notAfter;
    private final String nameConstraint;
    private final Long createdBy;
    private final Instant createdAt;
    private final Instant activatedAt;

    private Issuer(Builder b) {
        this.id = b.id;
        this.clusterId = b.clusterId;
        this.state = Objects.requireNonNull(b.state, "state");
        this.keyStore = Objects.requireNonNull(b.keyStore, "keyStore");
        this.keyRef = b.keyRef;
        this.publicKeySha256 = Objects.requireNonNull(b.publicKeySha256, "publicKeySha256");
        this.csr = Objects.requireNonNull(b.csr, "csr");
        this.certificate = b.certificate;
        this.chain = b.chain;
        this.fingerprint = b.fingerprint;
        this.notBefore = b.notBefore;
        this.notAfter = b.notAfter;
        this.nameConstraint = b.nameConstraint;
        this.createdBy = b.createdBy;
        this.createdAt = Objects.requireNonNull(b.createdAt, "createdAt");
        this.activatedAt = b.activatedAt;

        if (state == IssuerState.ACTIVE
                && (certificate == null
                        || chain == null
                        || fingerprint == null
                        || notBefore == null
                        || notAfter == null
                        || activatedAt == null)) {
            throw new IllegalArgumentException("an active issuer needs its signed chain");
        }
    }

    /**
     * @return a builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * @return a builder holding this issuer's values
     */
    public Builder toBuilder() {
        return new Builder()
                .id(id)
                .clusterId(clusterId)
                .state(state)
                .keyStore(keyStore)
                .keyRef(keyRef)
                .publicKeySha256(publicKeySha256)
                .csr(csr)
                .certificate(certificate)
                .chain(chain)
                .fingerprint(fingerprint)
                .notBefore(notBefore)
                .notAfter(notAfter)
                .nameConstraint(nameConstraint)
                .createdBy(createdBy)
                .createdAt(createdAt)
                .activatedAt(activatedAt);
    }

    /**
     * @return the id; 0 before it is stored
     */
    public long id() {
        return id;
    }

    /**
     * @return the cluster
     */
    public long clusterId() {
        return clusterId;
    }

    /**
     * @return the state
     */
    public IssuerState state() {
        return state;
    }

    /**
     * @return where the key is kept
     */
    public IssuerKeyStore keyStore() {
        return keyStore;
    }

    /**
     * @return the key's name in a KMS or HSM; empty for a key in the database
     */
    public Optional<String> keyRef() {
        return Optional.ofNullable(keyRef);
    }

    /**
     * @return the SHA-256 of the public key (SubjectPublicKeyInfo), hex
     */
    public String publicKeySha256() {
        return publicKeySha256;
    }

    /**
     * @return the certificate request, PEM
     */
    public String csr() {
        return csr;
    }

    /**
     * @return the intermediate, PEM; empty while waiting
     */
    public Optional<String> certificate() {
        return Optional.ofNullable(certificate);
    }

    /**
     * @return the CAs above the intermediate, the anchor last, PEM; empty while waiting
     */
    public Optional<String> chain() {
        return Optional.ofNullable(chain);
    }

    /**
     * @return the intermediate's SHA-256, hex; empty while waiting
     */
    public Optional<String> fingerprint() {
        return Optional.ofNullable(fingerprint);
    }

    /**
     * @return the start of the intermediate's validity; empty while waiting
     */
    public Optional<Instant> notBefore() {
        return Optional.ofNullable(notBefore);
    }

    /**
     * @return the end of the intermediate's validity; empty while waiting
     */
    public Optional<Instant> notAfter() {
        return Optional.ofNullable(notAfter);
    }

    /**
     * @return the trust domain the intermediate is limited to; empty while waiting or when it has
     *     no name constraint
     */
    public Optional<String> nameConstraint() {
        return Optional.ofNullable(nameConstraint);
    }

    /**
     * @return who made the key, empty once that user is gone
     */
    public Optional<Long> createdBy() {
        return Optional.ofNullable(createdBy);
    }

    /**
     * @return when the key was made
     */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * @return when its signed chain was taken; empty while waiting
     */
    public Optional<Instant> activatedAt() {
        return Optional.ofNullable(activatedAt);
    }

    /**
     * @param now now
     * @return whether it is active and its intermediate has not ended
     */
    public boolean isUsable(Instant now) {
        return state == IssuerState.ACTIVE && notAfter.isAfter(now);
    }

    @Override
    public String toString() {
        return "Issuer{"
                + id
                + ", cluster "
                + clusterId
                + ", "
                + state.id()
                + ", "
                + keyStore.id()
                + (notAfter == null ? "" : ", until " + notAfter)
                + "}";
    }

    /** Builds an {@link Issuer}. */
    public static final class Builder {

        private long id;
        private long clusterId;
        private IssuerState state;
        private IssuerKeyStore keyStore;
        private String keyRef;
        private String publicKeySha256;
        private String csr;
        private String certificate;
        private String chain;
        private String fingerprint;
        private Instant notBefore;
        private Instant notAfter;
        private String nameConstraint;
        private Long createdBy;
        private Instant createdAt;
        private Instant activatedAt;

        private Builder() {}

        /**
         * @param value the id
         * @return this builder
         */
        public Builder id(long value) {
            this.id = value;
            return this;
        }

        /**
         * @param value the cluster
         * @return this builder
         */
        public Builder clusterId(long value) {
            this.clusterId = value;
            return this;
        }

        /**
         * @param value the state
         * @return this builder
         */
        public Builder state(IssuerState value) {
            this.state = value;
            return this;
        }

        /**
         * @param value where the key is kept
         * @return this builder
         */
        public Builder keyStore(IssuerKeyStore value) {
            this.keyStore = value;
            return this;
        }

        /**
         * @param value the key's name in a KMS or HSM, or null
         * @return this builder
         */
        public Builder keyRef(String value) {
            this.keyRef = value;
            return this;
        }

        /**
         * @param value the SHA-256 of the public key, hex
         * @return this builder
         */
        public Builder publicKeySha256(String value) {
            this.publicKeySha256 = value;
            return this;
        }

        /**
         * @param value the certificate request, PEM
         * @return this builder
         */
        public Builder csr(String value) {
            this.csr = value;
            return this;
        }

        /**
         * @param value the intermediate, PEM, or null
         * @return this builder
         */
        public Builder certificate(String value) {
            this.certificate = value;
            return this;
        }

        /**
         * @param value the CAs above it, PEM, or null
         * @return this builder
         */
        public Builder chain(String value) {
            this.chain = value;
            return this;
        }

        /**
         * @param value the intermediate's SHA-256, or null
         * @return this builder
         */
        public Builder fingerprint(String value) {
            this.fingerprint = value;
            return this;
        }

        /**
         * @param value the start of validity, or null
         * @return this builder
         */
        public Builder notBefore(Instant value) {
            this.notBefore = value;
            return this;
        }

        /**
         * @param value the end of validity, or null
         * @return this builder
         */
        public Builder notAfter(Instant value) {
            this.notAfter = value;
            return this;
        }

        /**
         * @param value the trust domain it is limited to, or null
         * @return this builder
         */
        public Builder nameConstraint(String value) {
            this.nameConstraint = value;
            return this;
        }

        /**
         * @param value who made the key, or null
         * @return this builder
         */
        public Builder createdBy(Long value) {
            this.createdBy = value;
            return this;
        }

        /**
         * @param value when the key was made
         * @return this builder
         */
        public Builder createdAt(Instant value) {
            this.createdAt = value;
            return this;
        }

        /**
         * @param value when the signed chain was taken, or null
         * @return this builder
         */
        public Builder activatedAt(Instant value) {
            this.activatedAt = value;
            return this;
        }

        /**
         * @return the issuer
         */
        public Issuer build() {
            return new Issuer(this);
        }
    }
}
