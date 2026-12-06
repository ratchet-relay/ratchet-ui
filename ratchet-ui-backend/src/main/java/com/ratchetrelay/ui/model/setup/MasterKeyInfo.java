package com.ratchetrelay.ui.model.setup;

/**
 * The master key as wizard step 4 shows it: its id, where it comes from, and whether the installer
 * confirmed a copy is kept (the key is then bound to this install). Never the key.
 */
public final class MasterKeyInfo {

    private final String keyId;
    private final String source;
    private final boolean keyStored;

    /**
     * @param keyId the key id (the first bytes of its SHA-256, hex)
     * @param source where it comes from, such as {@code the file /run/secrets/key}
     * @param keyStored whether step 4 is done
     */
    public MasterKeyInfo(String keyId, String source, boolean keyStored) {
        this.keyId = keyId;
        this.source = source;
        this.keyStored = keyStored;
    }

    /**
     * @return the key id
     */
    public String keyId() {
        return keyId;
    }

    /**
     * @return where the key comes from
     */
    public String source() {
        return source;
    }

    /**
     * @return true once the installer confirmed a copy is kept
     */
    public boolean keyStored() {
        return keyStored;
    }

    @Override
    public String toString() {
        return "MasterKeyInfo{keyId="
                + keyId
                + ", source="
                + source
                + ", keyStored="
                + keyStored
                + "}";
    }
}
