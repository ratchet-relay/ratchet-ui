package com.ratchetrelay.ui.crypto;

import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.ECKey;
import java.security.interfaces.EdECKey;
import java.security.interfaces.RSAKey;
import java.util.List;

/**
 * Checks an enrollment's signature over its challenge (u5.md section 3.1) as WebCrypto makes it:
 * ECDSA P-256 with SHA-256 and P-384 with SHA-384 as {@code r||s} (IEEE P1363, not DER), Ed25519,
 * and RSA PKCS#1 v1.5 with SHA-256.
 */
public final class ChallengeSignatures {

    /** The algorithms the browser may sign with, as JOSE names them. */
    public static final List<String> ALGORITHMS = List.of("ES256", "ES384", "EdDSA", "RS256");

    private static final int P256_BITS = 256;
    private static final int P384_BITS = 384;

    private ChallengeSignatures() {}

    /**
     * @param key the leaf's public key
     * @param data the bytes signed
     * @param signature the signature
     * @return whether the signature checks; false for a key type outside {@link #ALGORITHMS}
     */
    public static boolean verify(PublicKey key, byte[] data, byte[] signature) {
        String algorithm = algorithm(key);

        if (algorithm == null) {
            return false;
        }

        try {
            Signature verifier = Signature.getInstance(algorithm);
            verifier.initVerify(key);
            verifier.update(data);
            return verifier.verify(signature);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return false;
        }
    }

    /** The JDK's name of the signature a key makes, or null for one not taken. */
    private static String algorithm(PublicKey key) {
        if (key instanceof ECKey ec) {
            int bits = ec.getParams().getCurve().getField().getFieldSize();

            if (bits == P256_BITS) {
                return "SHA256withECDSAinP1363Format";
            }

            return bits == P384_BITS ? "SHA384withECDSAinP1363Format" : null;
        }

        if (key instanceof RSAKey) {
            return "SHA256withRSA";
        }

        if (key instanceof EdECKey ed && "Ed25519".equalsIgnoreCase(ed.getParams().getName())) {
            return "Ed25519";
        }

        return null;
    }
}
