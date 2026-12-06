package com.ratchetrelay.ui.model.certificate;

import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Objects;

/**
 * The key and chain a client presents: a user's unwrapped private key and its certificate chain,
 * leaf first. In memory only; a JDK key cannot be zeroed, so it lives as long as the client built
 * from it.
 */
public final class ClientKey {

    private final PrivateKey privateKey;
    private final List<X509Certificate> chain;

    /**
     * @param privateKey the private key; a secret
     * @param chain the chain, leaf first
     */
    public ClientKey(PrivateKey privateKey, List<X509Certificate> chain) {
        this.privateKey = Objects.requireNonNull(privateKey, "privateKey");
        this.chain = List.copyOf(chain);

        if (this.chain.isEmpty()) {
            throw new IllegalArgumentException("a chain needs its leaf");
        }
    }

    /**
     * @return the private key; a secret
     */
    public PrivateKey privateKey() {
        return privateKey;
    }

    /**
     * @return the chain, leaf first
     */
    public List<X509Certificate> chain() {
        return chain;
    }

    @Override
    public String toString() {
        return "ClientKey{" + chain.get(0).getSubjectX500Principal().getName() + "}";
    }
}
