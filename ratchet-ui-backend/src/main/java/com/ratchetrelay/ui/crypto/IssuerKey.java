package com.ratchetrelay.ui.crypto;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.util.HexFormat;
import org.bouncycastle.operator.ContentSigner;

/**
 * An issuer's key: the UI's intermediate CA key for one cluster, EC P-256. One implementation per
 * place it is kept, named by kind ({@link DatabaseIssuerKey}; a KMS or HSM later). Signs a CSR and
 * session certificates; the private key itself is never handed out.
 */
public interface IssuerKey {

    /**
     * @return the public key
     */
    PublicKey publicKey();

    /**
     * A signer for one signature (SHA-256 with ECDSA), as Bouncy Castle's builders take it.
     *
     * @return the signer
     */
    ContentSigner signer();

    /**
     * @return the SHA-256 of the public key's SubjectPublicKeyInfo, hex
     */
    default String publicKeySha256() {
        return publicKeySha256(publicKey());
    }

    /**
     * @param key a public key
     * @return the SHA-256 of its SubjectPublicKeyInfo, hex
     */
    static String publicKeySha256(PublicKey key) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(key.getEncoded()));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 of a public key", e);
        }
    }
}
