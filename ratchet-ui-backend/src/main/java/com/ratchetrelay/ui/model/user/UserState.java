package com.ratchetrelay.ui.model.user;

import java.util.Locale;

/** Where a user stands. */
public enum UserState {
    /**
     * Registered, waiting for a UI admin's approval: signs in, sees only "waiting for approval".
     */
    PENDING,
    /** Uses the UI. */
    ACTIVE,
    /** Cannot sign in; any session ends at its next request. */
    DISABLED;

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
     * @throws IllegalArgumentException when unknown
     */
    public static UserState fromId(String id) {
        for (UserState s : values()) {
            if (s.id().equals(id)) {
                return s;
            }
        }

        throw new IllegalArgumentException(
                "unknown user state \"" + id + "\": pending, active or disabled");
    }
}
