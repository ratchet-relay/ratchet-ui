package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.exception.CryptoException;

/**
 * Seals and opens secrets with the master key (AES-256-GCM). A sealed value is: version (1 byte,
 * 1), key id (8), nonce (12), ciphertext with the 16-byte tag. The context (for example {@code
 * auth_provider.client_secret:3}) is bound in as associated data, so a value moved to another row
 * or column does not open.
 */
public interface Keyring {

    /**
     * Whether a master key is in use.
     *
     * @return true once {@link #use(MasterKey)} was called
     */
    boolean isReady();

    /**
     * Puts a master key in use.
     *
     * @param key the key
     */
    void use(MasterKey key);

    /**
     * The id of the key in use.
     *
     * @return the id
     * @throws IllegalStateException when no key is in use
     */
    String keyId();

    /**
     * Seals a secret.
     *
     * @param plain the secret
     * @param context where it will be stored
     * @return the sealed value
     * @throws IllegalStateException when no key is in use
     */
    byte[] seal(byte[] plain, String context);

    /**
     * Opens a sealed value.
     *
     * @param sealed the sealed value
     * @param context the context it was sealed with
     * @return the secret
     * @throws CryptoException when it does not open (another key, another context, changed bytes)
     * @throws IllegalStateException when no key is in use
     */
    byte[] open(byte[] sealed, String context);
}
