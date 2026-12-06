package com.ratchetrelay.ui.crypto;

import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.Objects;

/**
 * A cluster's active issuer, ready to sign session certificates: the intermediate certificate and
 * its {@link IssuerKey}, opened for one issuance (never cached). The key itself is never handed
 * out.
 */
public final class IssuerSigner {

    private final long issuerId;
    private final long clusterId;
    private final IssuerKey key;
    private final X509Certificate intermediate;
    private final String fingerprint;

    /**
     * @param issuerId the issuer row
     * @param clusterId the cluster
     * @param key the opened key
     * @param intermediate the intermediate certificate the operator signed for the key
     * @param fingerprint the intermediate's SHA-256 fingerprint, hex
     */
    public IssuerSigner(
            long issuerId,
            long clusterId,
            IssuerKey key,
            X509Certificate intermediate,
            String fingerprint) {
        this.issuerId = issuerId;
        this.clusterId = clusterId;
        this.key = Objects.requireNonNull(key, "key");
        this.intermediate = Objects.requireNonNull(intermediate, "intermediate");
        this.fingerprint = Objects.requireNonNull(fingerprint, "fingerprint");
    }

    /**
     * @return the issuer row
     */
    public long issuerId() {
        return issuerId;
    }

    /**
     * @return the cluster
     */
    public long clusterId() {
        return clusterId;
    }

    /**
     * @return the key that signs
     */
    public IssuerKey key() {
        return key;
    }

    /**
     * @return the intermediate certificate
     */
    public X509Certificate intermediate() {
        return intermediate;
    }

    /**
     * @return the intermediate's SHA-256 fingerprint, hex
     */
    public String fingerprint() {
        return fingerprint;
    }

    /**
     * @return the end of the intermediate's validity
     */
    public Instant notAfter() {
        return intermediate.getNotAfter().toInstant();
    }

    @Override
    public String toString() {
        return "IssuerSigner{issuer=" + issuerId + ", cluster=" + clusterId + "}";
    }
}
