package com.ratchetrelay.ui.model.user;

import java.util.Locale;

/** Who becomes a user at first sign-in. */
public enum RegistrationMode {
    /** Anyone who may sign in (allowed domains) is a user at once. */
    OPEN,
    /** New users wait until a UI admin approves them. */
    APPROVAL;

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
     * @return the mode
     * @throws IllegalArgumentException when unknown
     */
    public static RegistrationMode fromId(String id) {
        for (RegistrationMode m : values()) {
            if (m.id().equals(id)) {
                return m;
            }
        }

        throw new IllegalArgumentException(
                "unknown registration mode \"" + id + "\": open or approval");
    }
}
