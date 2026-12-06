package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.config.BootstrapSettings;
import com.ratchetrelay.ui.exception.CryptoException;
import java.util.Optional;

/**
 * The master key from the property {@code ratchet.ui.master-key} or the environment variable {@code
 * RATCHET_UI_MASTER_KEY} (base64 of 32 bytes). The production choice, with a secret manager filling
 * the variable.
 */
public final class EnvironmentMasterKeySource implements MasterKeySource {

    /** The kind name. */
    public static final String KIND = "environment";

    private final BootstrapSettings settings;

    /**
     * @param settings the bootstrap values (the key is read as a preset only, never from the file)
     */
    public EnvironmentMasterKeySource(BootstrapSettings settings) {
        this.settings = settings;
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public boolean isAvailable() {
        return settings.preset(BootstrapSettings.MASTER_KEY).isPresent();
    }

    @Override
    public MasterKey load() {
        Optional<String> text = settings.preset(BootstrapSettings.MASTER_KEY);

        if (text.isEmpty()) {
            throw new CryptoException(
                    "RATCHET_UI_MASTER_KEY (or ratchet.ui.master-key) is not set");
        }

        try {
            return MasterKey.fromBase64(text.get());
        } catch (CryptoException e) {
            throw new CryptoException("RATCHET_UI_MASTER_KEY: " + e.getMessage());
        }
    }
}
