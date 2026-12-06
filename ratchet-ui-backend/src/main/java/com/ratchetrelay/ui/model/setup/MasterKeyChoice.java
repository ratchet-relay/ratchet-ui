package com.ratchetrelay.ui.model.setup;

import com.ratchetrelay.ui.exception.SetupException;
import java.util.Locale;

/** Where the installer chose to keep the master key in step 4. */
public enum MasterKeyChoice {
    /** The {@code RATCHET_UI_MASTER_KEY} variable (production). */
    ENVIRONMENT,
    /** A generated {@code master.key} file in the data directory (development). */
    FILE;

    /**
     * @param id {@code environment} or {@code file}, any case
     * @return the choice
     * @throws SetupException {@link SetupException.Reason#INVALID} for another name
     */
    public static MasterKeyChoice fromId(String id) {
        for (MasterKeyChoice choice : values()) {
            if (choice.name().equalsIgnoreCase(id)) {
                return choice;
            }
        }

        throw new SetupException(
                SetupException.Reason.INVALID,
                "unknown master key source \"" + id + "\": environment or file");
    }

    /**
     * @return {@code environment} or {@code file}
     */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
