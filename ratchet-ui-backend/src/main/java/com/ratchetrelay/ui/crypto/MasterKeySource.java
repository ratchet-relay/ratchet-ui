package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.exception.CryptoException;

/**
 * Where the master key comes from: {@code RATCHET_UI_MASTER_KEY}, the key or a file holding it. A
 * KMS source comes later, in the same variable.
 */
public interface MasterKeySource {

    /**
     * Where the key is, for the wizard and the log: {@code the variable RATCHET_UI_MASTER_KEY} or
     * {@code the file /run/secrets/key}. Never the key.
     *
     * @return the description
     */
    String describe();

    /**
     * Loads the key (and, for a file, checks it again).
     *
     * @return the key
     * @throws CryptoException when it is missing, invalid, or its file not usable
     */
    MasterKey load();
}
