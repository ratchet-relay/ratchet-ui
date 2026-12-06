package com.ratchetrelay.ui.model.unlock;

import java.util.Locale;

/** Where a passkey's enrollment stands. */
public enum PasskeyState {
    /** Created; the PRF ceremony of the enrollment is not done: it neither signs in nor unlocks. */
    PENDING,
    /** Enrolled: it signs in, and unlocks when it wraps the data key. */
    READY;

    /**
     * @return the stored form, lower case
     */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Reads the stored form.
     *
     * @param id the stored form
     * @return the state
     */
    public static PasskeyState fromId(String id) {
        return valueOf(id.toUpperCase(Locale.ROOT));
    }
}
