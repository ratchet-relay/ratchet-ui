package com.ratchetrelay.ui.model.issuer;

import java.util.Locale;

/** Where an issuer (the UI's intermediate CA for a cluster) stands. */
public enum IssuerState {
    /** A key and CSR wait for the operator's signed chain. */
    WAITING,
    /** Signed: the UI issues session certificates under it. */
    ACTIVE;

    /**
     * @return the stored and sent form, lower case
     */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * The state of its stored form.
     *
     * @param id {@code waiting} or {@code active}
     * @return the state
     * @throws IllegalArgumentException for another value
     */
    public static IssuerState fromId(String id) {
        for (IssuerState s : values()) {
            if (s.id().equals(id)) {
                return s;
            }
        }

        throw new IllegalArgumentException("no issuer state " + id);
    }
}
