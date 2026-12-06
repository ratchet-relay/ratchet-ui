package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import com.ratchetrelay.ui.exception.CryptoException;
import com.ratchetrelay.ui.support.SecretReference;

/**
 * The master key from the environment variable {@code RATCHET_UI_MASTER_KEY} (or the property
 * {@code ratchet.ui.master-key}): base64 of 32 bytes, or {@code file:} and an absolute path to a
 * file holding that (see {@link SecretReference} for the checks of the file). Both are production
 * forms. Base64 never holds {@code :}, so the two cannot be confused.
 */
public final class EnvironmentMasterKeySource implements MasterKeySource {

    /** The variable, as messages name it. */
    public static final String VARIABLE = "RATCHET_UI_MASTER_KEY";

    private final RatchetUiConfiguration ui;

    /**
     * @param ui the properties
     */
    public EnvironmentMasterKeySource(RatchetUiConfiguration ui) {
        this.ui = ui;
    }

    @Override
    public String describe() {
        String given = given();

        if (given == null) {
            return "nothing: " + VARIABLE + " is not set";
        }

        if (SecretReference.isFile(given)) {
            try {
                return "the file " + SecretReference.path(VARIABLE, given);
            } catch (IllegalStateException e) {
                return "a file reference that is not valid";
            }
        }

        return "the variable " + VARIABLE;
    }

    @Override
    public MasterKey load() {
        String given = given();

        if (given == null) {
            throw new CryptoException(
                    VARIABLE
                            + " (or ratchet.ui.master-key) is not set: base64 of 32 random bytes"
                            + " (openssl rand -base64 32), or file:/absolute/path to a file"
                            + " holding that");
        }

        String text;

        try {
            text = SecretReference.resolve(VARIABLE, given);
        } catch (IllegalStateException e) {
            throw new CryptoException(e.getMessage(), e);
        }

        try {
            return MasterKey.fromBase64(text);
        } catch (CryptoException e) {
            throw new CryptoException(
                    VARIABLE
                            + (SecretReference.isFile(given) ? " (its file)" : "")
                            + ": "
                            + e.getMessage());
        }
    }

    private String given() {
        String value = ui.masterKey();
        return value == null || value.isBlank() ? null : value.strip();
    }
}
