package com.ratchetrelay.ui.model.certificate;

import java.time.Instant;
import java.util.Objects;

/** What the UI shows of a certificate: names, dates, fingerprint, key type. Nothing secret. */
public final class CertificateInfo {

    private final String spiffeId;
    private final String subject;
    private final String issuer;
    private final String serialNumber;
    private final Instant notBefore;
    private final Instant notAfter;
    private final String fingerprintSha256;
    private final int chainLength;
    private final String keyAlgorithm;

    private CertificateInfo(Builder b) {
        this.spiffeId = Objects.requireNonNull(b.spiffeId, "spiffeId");
        this.subject = Objects.requireNonNull(b.subject, "subject");
        this.issuer = Objects.requireNonNull(b.issuer, "issuer");
        this.serialNumber = Objects.requireNonNull(b.serialNumber, "serialNumber");
        this.notBefore = Objects.requireNonNull(b.notBefore, "notBefore");
        this.notAfter = Objects.requireNonNull(b.notAfter, "notAfter");
        this.fingerprintSha256 = Objects.requireNonNull(b.fingerprintSha256, "fingerprintSha256");
        this.chainLength = b.chainLength;
        this.keyAlgorithm = Objects.requireNonNull(b.keyAlgorithm, "keyAlgorithm");
    }

    /**
     * @return a builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * @return the principal
     */
    public String spiffeId() {
        return spiffeId;
    }

    /**
     * @return the leaf's subject (RFC 2253)
     */
    public String subject() {
        return subject;
    }

    /**
     * @return the leaf's issuer (RFC 2253)
     */
    public String issuer() {
        return issuer;
    }

    /**
     * @return the leaf's serial number, hex
     */
    public String serialNumber() {
        return serialNumber;
    }

    /**
     * @return the start of validity
     */
    public Instant notBefore() {
        return notBefore;
    }

    /**
     * @return the end of validity
     */
    public Instant notAfter() {
        return notAfter;
    }

    /**
     * @return SHA-256 of the leaf's DER, lower-case hex
     */
    public String fingerprintSha256() {
        return fingerprintSha256;
    }

    /**
     * @return certificates in the chain, the leaf included
     */
    public int chainLength() {
        return chainLength;
    }

    /**
     * @return the key type, such as {@code EC P-256}, {@code RSA 2048}, {@code Ed25519}
     */
    public String keyAlgorithm() {
        return keyAlgorithm;
    }

    @Override
    public String toString() {
        return "CertificateInfo{"
                + spiffeId
                + ", "
                + keyAlgorithm
                + ", until "
                + notAfter
                + ", "
                + fingerprintSha256
                + "}";
    }

    /** Builds a {@link CertificateInfo}. */
    public static final class Builder {

        private String spiffeId;
        private String subject;
        private String issuer;
        private String serialNumber;
        private Instant notBefore;
        private Instant notAfter;
        private String fingerprintSha256;
        private int chainLength;
        private String keyAlgorithm;

        private Builder() {}

        /**
         * @param value the principal
         * @return this builder
         */
        public Builder spiffeId(String value) {
            this.spiffeId = value;
            return this;
        }

        /**
         * @param value the subject
         * @return this builder
         */
        public Builder subject(String value) {
            this.subject = value;
            return this;
        }

        /**
         * @param value the issuer
         * @return this builder
         */
        public Builder issuer(String value) {
            this.issuer = value;
            return this;
        }

        /**
         * @param value the serial number, hex
         * @return this builder
         */
        public Builder serialNumber(String value) {
            this.serialNumber = value;
            return this;
        }

        /**
         * @param value start of validity
         * @return this builder
         */
        public Builder notBefore(Instant value) {
            this.notBefore = value;
            return this;
        }

        /**
         * @param value end of validity
         * @return this builder
         */
        public Builder notAfter(Instant value) {
            this.notAfter = value;
            return this;
        }

        /**
         * @param value SHA-256 fingerprint, hex
         * @return this builder
         */
        public Builder fingerprintSha256(String value) {
            this.fingerprintSha256 = value;
            return this;
        }

        /**
         * @param value chain length
         * @return this builder
         */
        public Builder chainLength(int value) {
            this.chainLength = value;
            return this;
        }

        /**
         * @param value key type
         * @return this builder
         */
        public Builder keyAlgorithm(String value) {
            this.keyAlgorithm = value;
            return this;
        }

        /**
         * @return the info
         */
        public CertificateInfo build() {
            return new CertificateInfo(this);
        }
    }
}
