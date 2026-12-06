package com.ratchetrelay.ui.model.issuer;

import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A signed chain that passed the checks of {@code support.IssuerChains}: the intermediate, the CAs
 * above it (the anchor last), the forms to store, and what the answer warns about.
 */
public final class CheckedIssuerChain {

    private final X509Certificate intermediate;
    private final List<X509Certificate> above;
    private final String certificatePem;
    private final String chainPem;
    private final String fingerprint;
    private final String anchorFingerprint;
    private final String nameConstraint;
    private final List<String> warnings;

    private CheckedIssuerChain(Builder b) {
        this.intermediate = Objects.requireNonNull(b.intermediate, "intermediate");
        this.above = List.copyOf(b.above);
        this.certificatePem = Objects.requireNonNull(b.certificatePem, "certificatePem");
        this.chainPem = Objects.requireNonNull(b.chainPem, "chainPem");
        this.fingerprint = Objects.requireNonNull(b.fingerprint, "fingerprint");
        this.anchorFingerprint = Objects.requireNonNull(b.anchorFingerprint, "anchorFingerprint");
        this.nameConstraint = b.nameConstraint;
        this.warnings = List.copyOf(b.warnings);

        if (above.isEmpty()) {
            throw new IllegalArgumentException("a chain has at least one CA above the issuer");
        }
    }

    /**
     * @return a builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * @return the intermediate (the issuer's certificate)
     */
    public X509Certificate intermediate() {
        return intermediate;
    }

    /**
     * @return the CAs above it, in order, the anchor last
     */
    public List<X509Certificate> above() {
        return above;
    }

    /**
     * @return the anchor: the last CA given (the cluster's client CA, or one above it)
     */
    public X509Certificate anchor() {
        return above.get(above.size() - 1);
    }

    /**
     * @return the intermediate, PEM
     */
    public String certificatePem() {
        return certificatePem;
    }

    /**
     * @return the CAs above it, PEM
     */
    public String chainPem() {
        return chainPem;
    }

    /**
     * @return the intermediate's SHA-256, hex
     */
    public String fingerprint() {
        return fingerprint;
    }

    /**
     * @return the anchor's SHA-256, hex
     */
    public String anchorFingerprint() {
        return anchorFingerprint;
    }

    /**
     * @return the start of the intermediate's validity
     */
    public Instant notBefore() {
        return intermediate.getNotBefore().toInstant();
    }

    /**
     * @return the end of the intermediate's validity
     */
    public Instant notAfter() {
        return intermediate.getNotAfter().toInstant();
    }

    /**
     * @return the trust domain its name constraint allows, empty for none
     */
    public Optional<String> nameConstraint() {
        return Optional.ofNullable(nameConstraint);
    }

    /**
     * @return what the answer warns about (no name constraint, an end within the banner days)
     */
    public List<String> warnings() {
        return warnings;
    }

    @Override
    public String toString() {
        return "CheckedIssuerChain{" + fingerprint + ", " + above.size() + " above}";
    }

    /** Builds a {@link CheckedIssuerChain}. */
    public static final class Builder {

        private X509Certificate intermediate;
        private List<X509Certificate> above = new ArrayList<>();
        private String certificatePem;
        private String chainPem;
        private String fingerprint;
        private String anchorFingerprint;
        private String nameConstraint;
        private List<String> warnings = new ArrayList<>();

        private Builder() {}

        /**
         * @param value the intermediate
         * @return this builder
         */
        public Builder intermediate(X509Certificate value) {
            this.intermediate = value;
            return this;
        }

        /**
         * @param value the CAs above it, the anchor last
         * @return this builder
         */
        public Builder above(List<X509Certificate> value) {
            this.above = new ArrayList<>(value);
            return this;
        }

        /**
         * @param value the intermediate, PEM
         * @return this builder
         */
        public Builder certificatePem(String value) {
            this.certificatePem = value;
            return this;
        }

        /**
         * @param value the CAs above it, PEM
         * @return this builder
         */
        public Builder chainPem(String value) {
            this.chainPem = value;
            return this;
        }

        /**
         * @param value the intermediate's SHA-256
         * @return this builder
         */
        public Builder fingerprint(String value) {
            this.fingerprint = value;
            return this;
        }

        /**
         * @param value the anchor's SHA-256
         * @return this builder
         */
        public Builder anchorFingerprint(String value) {
            this.anchorFingerprint = value;
            return this;
        }

        /**
         * @param value the trust domain its name constraint allows, or null
         * @return this builder
         */
        public Builder nameConstraint(String value) {
            this.nameConstraint = value;
            return this;
        }

        /**
         * @param value the warnings
         * @return this builder
         */
        public Builder warnings(List<String> value) {
            this.warnings = new ArrayList<>(value);
            return this;
        }

        /**
         * @return the checked chain
         */
        public CheckedIssuerChain build() {
            return new CheckedIssuerChain(this);
        }
    }
}
