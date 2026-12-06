package com.ratchetrelay.ui.model.setup;

import java.util.Locale;

/** The databases the UI runs on. */
public enum DatabaseKind {

    /** A file in the data directory; the default, for one instance. */
    SQLITE,
    /** An external server; needed for several instances. */
    POSTGRESQL;

    /**
     * The name in the bootstrap file, the API and the migration folder.
     *
     * @return {@code sqlite} or {@code postgresql}
     */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * The kind for a name.
     *
     * @param id {@code sqlite} or {@code postgresql}, any case
     * @return the kind
     * @throws IllegalArgumentException for another name
     */
    public static DatabaseKind fromId(String id) {
        for (DatabaseKind kind : values()) {
            if (kind.id().equalsIgnoreCase(id)) {
                return kind;
            }
        }

        throw new IllegalArgumentException(
                "unknown database kind \"" + id + "\": sqlite or postgresql");
    }
}
