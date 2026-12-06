package com.ratchetrelay.ui.model.issuer;

import java.util.Locale;

/** Where an issuer's private key is kept. */
public enum IssuerKeyStore {
    /** In the database, sealed with the master key. */
    DATABASE;

    /**
     * @return the stored and sent form, lower case
     */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * The key store of its stored form.
     *
     * @param id {@code database}
     * @return the key store
     * @throws IllegalArgumentException for another value
     */
    public static IssuerKeyStore fromId(String id) {
        for (IssuerKeyStore s : values()) {
            if (s.id().equals(id)) {
                return s;
            }
        }

        throw new IllegalArgumentException("no issuer key store " + id);
    }
}
