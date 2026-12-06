package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.model.certificate.ClientKey;
import java.net.Socket;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.Objects;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.X509ExtendedKeyManager;

/**
 * A client key manager over one fixed key and chain: a user's stored key (mode {@code uploaded},
 * B), unwrapped for the session. It offers its one alias for the key's own type and ignores the
 * server's list of CA names, as {@link SessionKeyManager} does; it never acts for a server.
 */
public final class FixedKeyManager extends X509ExtendedKeyManager {

    private static final String ALIAS = "client";

    private final ClientKey key;

    /**
     * @param key the key and chain, leaf first
     */
    public FixedKeyManager(ClientKey key) {
        this.key = Objects.requireNonNull(key, "key");
    }

    @Override
    public String[] getClientAliases(String keyType, Principal[] issuers) {
        return fits(keyType, key) ? new String[] {ALIAS} : null;
    }

    @Override
    public String chooseClientAlias(String[] keyType, Principal[] issuers, Socket socket) {
        return choose(keyType);
    }

    @Override
    public String chooseEngineClientAlias(String[] keyType, Principal[] issuers, SSLEngine engine) {
        return choose(keyType);
    }

    @Override
    public X509Certificate[] getCertificateChain(String alias) {
        return ALIAS.equals(alias) ? key.chain().toArray(new X509Certificate[0]) : null;
    }

    @Override
    public PrivateKey getPrivateKey(String alias) {
        return ALIAS.equals(alias) ? key.privateKey() : null;
    }

    @Override
    public String[] getServerAliases(String keyType, Principal[] issuers) {
        return null;
    }

    @Override
    public String chooseServerAlias(String keyType, Principal[] issuers, Socket socket) {
        return null;
    }

    @Override
    public String chooseEngineServerAlias(String keyType, Principal[] issuers, SSLEngine engine) {
        return null;
    }

    @Override
    public String toString() {
        return "FixedKeyManager{" + key + "}";
    }

    private String choose(String[] keyTypes) {
        return fitsAny(keyTypes, key) ? ALIAS : null;
    }

    /**
     * Whether a key is of one of the types the handshake asks for: the JDK asks one type at a time
     * ({@code EC}, {@code RSA}, {@code RSASSA-PSS}, {@code EdDSA}) and takes an alias only when the
     * private key and the leaf's public key are both of that type.
     *
     * @param keyTypes the types asked for
     * @param key a key and chain
     * @return true when one fits
     */
    static boolean fitsAny(String[] keyTypes, ClientKey key) {
        if (keyTypes == null) {
            return false;
        }

        for (String t : keyTypes) {
            if (fits(t, key)) {
                return true;
            }
        }

        return false;
    }

    private static boolean fits(String keyType, ClientKey key) {
        return keyType != null
                && keyType.equals(key.privateKey().getAlgorithm())
                && keyType.equals(key.chain().get(0).getPublicKey().getAlgorithm());
    }
}
