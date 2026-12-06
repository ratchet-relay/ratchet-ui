package com.ratchetrelay.ui.model.certificate;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * A user's certificate for a cluster, as stored: the PEM chain and what the UI shows of it, the
 * private key sealed (encrypted under the user's data key, then the master key; empty where the UI
 * holds no key), and the last proof of admin on {@code *}.
 */
public final class UserCertificate {

    private final long userId;
    private final long clusterId;
    private final CertificateInfo info;
    private final String certificate;
    private final String privateKey;
    private final boolean adminAll;
    private final Instant rightsCheckedAt;
    private final Instant createdAt;
    private final Instant updatedAt;

    private UserCertificate(Builder b) {
        this.userId = b.userId;
        this.clusterId = b.clusterId;
        this.info = Objects.requireNonNull(b.info, "info");
        this.certificate = Objects.requireNonNull(b.certificate, "certificate");
        this.privateKey = b.privateKey;
        this.adminAll = b.adminAll;
        this.rightsCheckedAt = b.rightsCheckedAt;
        this.createdAt = Objects.requireNonNull(b.createdAt, "createdAt");
        this.updatedAt = Objects.requireNonNull(b.updatedAt, "updatedAt");
    }

    /**
     * Starts a builder.
     *
     * @param userId the user
     * @param clusterId the cluster
     * @return a builder
     */
    public static Builder builder(long userId, long clusterId) {
        return new Builder(userId, clusterId);
    }

    /**
     * @return the user
     */
    public long userId() {
        return userId;
    }

    /**
     * @return the cluster
     */
    public long clusterId() {
        return clusterId;
    }

    /**
     * @return what the UI shows
     */
    public CertificateInfo info() {
        return info;
    }

    /**
     * @return the PEM chain, leaf first
     */
    public String certificate() {
        return certificate;
    }

    /**
     * @return the sealed private key, base64; empty where the UI holds none
     */
    public Optional<String> privateKey() {
        return Optional.ofNullable(privateKey);
    }

    /**
     * @return whether the last proof found admin on {@code *}
     */
    public boolean adminAll() {
        return adminAll;
    }

    /**
     * @return when the rights were last read from the cluster
     */
    public Optional<Instant> rightsCheckedAt() {
        return Optional.ofNullable(rightsCheckedAt);
    }

    /**
     * @return when it was first uploaded
     */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * @return when it last changed
     */
    public Instant updatedAt() {
        return updatedAt;
    }

    @Override
    public String toString() {
        return "UserCertificate{user "
                + userId
                + ", cluster "
                + clusterId
                + ", "
                + info
                + (adminAll ? ", admin" : "")
                + "}";
    }

    /** Builds a {@link UserCertificate}. */
    public static final class Builder {

        private final long userId;
        private final long clusterId;
        private CertificateInfo info;
        private String certificate;
        private String privateKey;
        private boolean adminAll;
        private Instant rightsCheckedAt;
        private Instant createdAt;
        private Instant updatedAt;

        private Builder(long userId, long clusterId) {
            this.userId = userId;
            this.clusterId = clusterId;
        }

        /**
         * @param value what the UI shows
         * @return this builder
         */
        public Builder info(CertificateInfo value) {
            this.info = value;
            return this;
        }

        /**
         * @param value the PEM chain
         * @return this builder
         */
        public Builder certificate(String value) {
            this.certificate = value;
            return this;
        }

        /**
         * @param value the sealed private key, or null
         * @return this builder
         */
        public Builder privateKey(String value) {
            this.privateKey = value;
            return this;
        }

        /**
         * @param value the proof's answer
         * @return this builder
         */
        public Builder adminAll(boolean value) {
            this.adminAll = value;
            return this;
        }

        /**
         * @param value when the rights were read, or null
         * @return this builder
         */
        public Builder rightsCheckedAt(Instant value) {
            this.rightsCheckedAt = value;
            return this;
        }

        /**
         * @param value when first uploaded
         * @return this builder
         */
        public Builder createdAt(Instant value) {
            this.createdAt = value;
            return this;
        }

        /**
         * @param value when last changed
         * @return this builder
         */
        public Builder updatedAt(Instant value) {
            this.updatedAt = value;
            return this;
        }

        /**
         * @return the certificate
         */
        public UserCertificate build() {
            return new UserCertificate(this);
        }
    }
}
