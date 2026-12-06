package com.ratchetrelay.ui.model.certificate;

import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Objects;

/**
 * An upload that passed the checks: the chain (leaf first), its private key, and what the UI shows
 * of it.
 */
public final class UploadedCertificate {

    private final List<X509Certificate> chain;
    private final PrivateKey privateKey;
    private final CertificateInfo info;

    /**
     * @param chain the chain, leaf first
     * @param privateKey the leaf's key
     * @param info what the UI shows
     */
    public UploadedCertificate(
            List<X509Certificate> chain, PrivateKey privateKey, CertificateInfo info) {
        this.chain = List.copyOf(chain);
        this.privateKey = Objects.requireNonNull(privateKey, "privateKey");
        this.info = Objects.requireNonNull(info, "info");
    }

    /**
     * @return the chain, leaf first
     */
    public List<X509Certificate> chain() {
        return chain;
    }

    /**
     * @return the private key; a secret
     */
    public PrivateKey privateKey() {
        return privateKey;
    }

    /**
     * @return what the UI shows
     */
    public CertificateInfo info() {
        return info;
    }

    /**
     * @return the principal
     */
    public String spiffeId() {
        return info.spiffeId();
    }

    @Override
    public String toString() {
        return "UploadedCertificate{" + info + "}";
    }
}
