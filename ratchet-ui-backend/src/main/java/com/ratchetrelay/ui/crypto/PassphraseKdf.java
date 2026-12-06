package com.ratchetrelay.ui.crypto;

/** Turns a passphrase into an unlock key (Argon2id). */
public interface PassphraseKdf {

    /**
     * The parameters new passphrases get.
     *
     * @return the parameters
     */
    KdfParameters defaults();

    /**
     * Derives an unlock key. Slow on purpose; runs a bounded number at a time.
     *
     * @param passphrase the passphrase; zeroed by the caller after
     * @param salt       16 random bytes, stored with the passphrase
     * @param parameters the parameters stored with the passphrase
     * @return the 32-byte unlock key; the caller zeroes it when done
     */
    byte[] derive(char[] passphrase, byte[] salt, KdfParameters parameters);
}
