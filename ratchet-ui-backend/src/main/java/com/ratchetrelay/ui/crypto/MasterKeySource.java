package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.exception.CryptoException;

/** Where the master key comes from. Chosen in setup step 4; KMS and PKCS#11 sources come later. */
public interface MasterKeySource {

    /**
     * The name stored in the bootstrap file.
     *
     * @return {@code environment} or {@code file}
     */
    String kind();

    /**
     * Whether a key is there to load (the variable is set, the file exists).
     *
     * @return true when {@link #load()} can find a key
     */
    boolean isAvailable();

    /**
     * Loads the key.
     *
     * @return the key
     * @throws CryptoException when it is missing or invalid
     */
    MasterKey load();
}
