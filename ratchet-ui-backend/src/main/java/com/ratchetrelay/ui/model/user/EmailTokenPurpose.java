package com.ratchetrelay.ui.model.user;

import java.util.Locale;

/** What a link sent by mail is for. */
public enum EmailTokenPurpose {

    /** Confirms an address for a local account; the token's address is the one to set. */
    CONFIRM,
    /** Resets a local password; the token's address is the confirmed one it went to. */
    RESET;

    /**
     * @return the stored form, lower case
     */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * @param id the stored form
     * @return the purpose
     * @throws IllegalArgumentException for an unknown one
     */
    public static EmailTokenPurpose fromId(String id) {
        return valueOf(id.toUpperCase(Locale.ROOT));
    }
}
