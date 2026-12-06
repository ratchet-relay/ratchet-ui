package com.ratchetrelay.ui.model.certificate;

import java.math.BigInteger;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * A session certificate (mode {@code issued}, u5.md section 3.2): the key pair the UI made in
 * memory for one (session, cluster), and the certificate its issuer signed for the user's enrolled
 * SPIFFE ID. In memory only, never stored; a JDK key cannot be zeroed, so it lives as long as the
 * entry and the client built over it.
 */
public final class SessionCertificate {

    private final long userId;
    private final long clusterId;
    private final String spiffeId;
    private final PrivateKey privateKey;
    private final List<X509Certificate> chain;
    private final BigInteger serial;
    private final Instant notAfter;
    private final Instant renewAt;

    private SessionCertificate(Builder b) {
        this.userId = b.userId;
        this.clusterId = b.clusterId;
        this.spiffeId = Objects.requireNonNull(b.spiffeId, "spiffeId");
        this.privateKey = Objects.requireNonNull(b.privateKey, "privateKey");
        this.chain = List.copyOf(Objects.requireNonNull(b.chain, "chain"));
        this.serial = Objects.requireNonNull(b.serial, "serial");
        this.notAfter = Objects.requireNonNull(b.notAfter, "notAfter");
        this.renewAt = Objects.requireNonNull(b.renewAt, "renewAt");

        if (chain.size() != 2) {
            throw new IllegalArgumentException("a session chain is the certificate and its issuer");
        }
    }

    /**
     * @return a builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * @return a builder holding these values
     */
    public Builder toBuilder() {
        return builder()
                .userId(userId)
                .clusterId(clusterId)
                .spiffeId(spiffeId)
                .privateKey(privateKey)
                .chain(chain)
                .serial(serial)
                .notAfter(notAfter)
                .renewAt(renewAt);
    }

    /**
     * @return the user it was made for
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
     * @return the enrolled SPIFFE ID, the certificate's only URI name
     */
    public String spiffeId() {
        return spiffeId;
    }

    /**
     * @return the private key; a secret
     */
    public PrivateKey privateKey() {
        return privateKey;
    }

    /**
     * @return the chain a client presents: the session certificate, then the intermediate
     */
    public List<X509Certificate> chain() {
        return chain;
    }

    /**
     * @return the session certificate
     */
    public X509Certificate certificate() {
        return chain.get(0);
    }

    /**
     * @return the intermediate that signed it
     */
    public X509Certificate intermediate() {
        return chain.get(1);
    }

    /**
     * @return the session certificate's serial number
     */
    public BigInteger serial() {
        return serial;
    }

    /**
     * @return the serial number in hex, lower case, as the audit log and the log write it
     */
    public String serialHex() {
        return serial.toString(16);
    }

    /**
     * @return the end of its validity
     */
    public Instant notAfter() {
        return notAfter;
    }

    /**
     * @return when a call starting after it renews the certificate (two thirds of its life)
     */
    public Instant renewAt() {
        return renewAt;
    }

    /**
     * @param now now
     * @return whether a call starting now renews it
     */
    public boolean isDue(Instant now) {
        return !now.isBefore(renewAt);
    }

    /**
     * @return the key and chain, as a client presents them
     */
    public ClientKey clientKey() {
        return new ClientKey(privateKey, chain);
    }

    @Override
    public String toString() {
        return "SessionCertificate{user="
                + userId
                + ", cluster="
                + clusterId
                + ", spiffeId="
                + spiffeId
                + ", serial="
                + serialHex()
                + ", notAfter="
                + notAfter
                + "}";
    }

    /** Builds a {@link SessionCertificate}. */
    public static final class Builder {

        private long userId;
        private long clusterId;
        private String spiffeId;
        private PrivateKey privateKey;
        private List<X509Certificate> chain;
        private BigInteger serial;
        private Instant notAfter;
        private Instant renewAt;

        private Builder() {}

        /**
         * @param value the user
         * @return this builder
         */
        public Builder userId(long value) {
            this.userId = value;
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
         * @param value the enrolled SPIFFE ID
         * @return this builder
         */
        public Builder spiffeId(String value) {
            this.spiffeId = value;
            return this;
        }

        /**
         * @param value the private key
         * @return this builder
         */
        public Builder privateKey(PrivateKey value) {
            this.privateKey = value;
            return this;
        }

        /**
         * @param value the session certificate, then the intermediate
         * @return this builder
         */
        public Builder chain(List<X509Certificate> value) {
            this.chain = value;
            return this;
        }

        /**
         * @param value the serial number
         * @return this builder
         */
        public Builder serial(BigInteger value) {
            this.serial = value;
            return this;
        }

        /**
         * @param value the end of validity
         * @return this builder
         */
        public Builder notAfter(Instant value) {
            this.notAfter = value;
            return this;
        }

        /**
         * @param value when it is renewed
         * @return this builder
         */
        public Builder renewAt(Instant value) {
            this.renewAt = value;
            return this;
        }

        /**
         * @return the session certificate
         */
        public SessionCertificate build() {
            return new SessionCertificate(this);
        }
    }
}
