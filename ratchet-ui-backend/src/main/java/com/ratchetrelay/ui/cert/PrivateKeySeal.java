package com.ratchetrelay.ui.cert;

import com.ratchetrelay.ui.crypto.KeyWrap;
import com.ratchetrelay.ui.crypto.Keyring;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * How a user's private key is stored: its PKCS#8 bytes encrypted with AES-256-GCM under the user's
 * data key (associated data {@code user_cert|user:<uid>|cluster:<cid>}), then sealed with the
 * master key (context {@code user_cert.private_key:<uid>:<cid>}), as base64. Moved to another user
 * or cluster, it does not open.
 */
public final class PrivateKeySeal {

    private final Keyring keyring;
    private final SecureRandom random;

    /**
     * @param keyring the master key
     * @param random the source of nonces
     */
    public PrivateKeySeal(Keyring keyring, SecureRandom random) {
        this.keyring = keyring;
        this.random = random;
    }

    /**
     * Seals a private key.
     *
     * @param userId the user
     * @param clusterId the cluster
     * @param key the key
     * @param dataKey the user's data key; not wiped here
     * @return the stored form
     */
    public String seal(long userId, long clusterId, PrivateKey key, byte[] dataKey) {
        byte[] der = key.getEncoded();

        try {
            byte[] wrapped = KeyWrap.wrap(dataKey, der, associated(userId, clusterId), random);
            return Base64.getEncoder()
                    .encodeToString(keyring.seal(wrapped, context(userId, clusterId)));
        } finally {
            KeyWrap.wipe(der);
        }
    }

    /**
     * Opens a stored private key.
     *
     * @param userId the user
     * @param clusterId the cluster
     * @param sealed the stored form
     * @param dataKey the user's data key; not wiped here
     * @return the key
     * @throws com.ratchetrelay.ui.crypto.CryptoException when it does not open
     */
    public PrivateKey open(long userId, long clusterId, String sealed, byte[] dataKey) {
        byte[] wrapped =
                keyring.open(Base64.getDecoder().decode(sealed), context(userId, clusterId));
        byte[] der = KeyWrap.unwrap(dataKey, wrapped, associated(userId, clusterId));

        try {
            return DefaultCertificateUploads.pkcs8(der);
        } finally {
            KeyWrap.wipe(der);
        }
    }

    private static String associated(long userId, long clusterId) {
        return "user_cert|user:" + userId + "|cluster:" + clusterId;
    }

    private static String context(long userId, long clusterId) {
        return "user_cert.private_key:" + userId + ":" + clusterId;
    }
}
