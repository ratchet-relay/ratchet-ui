package com.ratchetrelay.ui.model.cluster;

import java.util.Locale;

/** How users of a cluster hold their certificates. */
public enum ClusterMode {
    /** Each user uploads a certificate and key; the key is wrapped by the user's unlock. */
    UPLOADED,
    /**
     * The UI issues short-lived session certificates under an intermediate CA (a later version).
     */
    ISSUED;

    /**
     * @return the stored and sent form, lower case
     */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * The mode of its stored or sent form.
     *
     * @param id {@code uploaded} or {@code issued}
     * @return the mode
     * @throws IllegalArgumentException for another value
     */
    public static ClusterMode fromId(String id) {
        for (ClusterMode m : values()) {
            if (m.id().equals(id)) {
                return m;
            }
        }

        throw new IllegalArgumentException("no cluster mode " + id);
    }
}
