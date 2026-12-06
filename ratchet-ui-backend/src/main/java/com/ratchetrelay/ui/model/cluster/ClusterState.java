package com.ratchetrelay.ui.model.cluster;

import java.util.Locale;

/** Whether a cluster entry is in use. */
public enum ClusterState {
    /** In use. */
    ACTIVE,
    /**
     * Added in mode {@code issued} and not in use yet: its creator has the intermediate signed,
     * then enrolls and is proven admin on {@code *} there. Listed to UI admins only; only its
     * creator acts on it.
     */
    PENDING;

    /**
     * @return the stored and sent form, lower case
     */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * The state of its stored form.
     *
     * @param id {@code active} or {@code pending}
     * @return the state
     * @throws IllegalArgumentException for another value
     */
    public static ClusterState fromId(String id) {
        for (ClusterState s : values()) {
            if (s.id().equals(id)) {
                return s;
            }
        }

        throw new IllegalArgumentException("no cluster state " + id);
    }
}
