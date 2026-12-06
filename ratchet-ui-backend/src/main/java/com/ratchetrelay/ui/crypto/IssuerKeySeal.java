package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.exception.CryptoException;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

/**
 * How an issuer key kept in the database is stored: its PKCS#8 bytes sealed with the master key
 * (context {@code cluster_issuer.private_key:<cluster id>:<issuer id>}), as base64. Moved to
 * another row or cluster, it does not open. The bytes are wiped once sealed or parsed.
 */
public final class IssuerKeySeal {

    private final Keyring keyring;

    /**
     * @param keyring the master key
     */
    public IssuerKeySeal(Keyring keyring) {
        this.keyring = keyring;
    }

    /**
     * Seals an issuer key.
     *
     * @param clusterId the cluster
     * @param issuerId the issuer row
     * @param key the key
     * @return the stored form
     */
    public String seal(long clusterId, long issuerId, DatabaseIssuerKey key) {
        byte[] der = key.privateKey().getEncoded();

        try {
            return Base64.getEncoder()
                    .encodeToString(keyring.seal(der, context(clusterId, issuerId)));
        } finally {
            KeyWrap.wipe(der);
        }
    }

    /**
     * Opens a stored issuer key.
     *
     * @param clusterId the cluster
     * @param issuerId the issuer row
     * @param sealed the stored form
     * @param publicKey its public key (from the CSR or the certificate)
     * @return the key
     * @throws CryptoException when it does not open, or is not an EC key
     */
    public DatabaseIssuerKey open(
            long clusterId, long issuerId, String sealed, PublicKey publicKey) {
        byte[] der = keyring.open(Base64.getDecoder().decode(sealed), context(clusterId, issuerId));

        try {
            PrivateKey key =
                    KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(der));
            return new DatabaseIssuerKey(key, publicKey);
        } catch (GeneralSecurityException e) {
            throw new CryptoException("the stored issuer key is not an EC key");
        } finally {
            KeyWrap.wipe(der);
        }
    }

    private static String context(long clusterId, long issuerId) {
        return "cluster_issuer.private_key:" + clusterId + ":" + issuerId;
    }
}
