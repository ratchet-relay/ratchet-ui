package com.ratchetrelay.ui.model.node;

import java.util.Locale;
import java.util.Optional;

/** A cluster setting that can be changed, by its name in a path (kebab case). */
public enum ClusterSetting {
    /** The largest frame a node takes, in bytes. */
    MAX_FRAME_BYTES,
    /** How many appends a leader sends ahead of the answers. */
    MAX_INFLIGHT_APPENDS,
    /** The fewest voters the cluster may shrink to. */
    MIN_VOTERS,
    /** The most data groups. */
    MAX_GROUPS;

    /**
     * @return the name in a path, such as {@code min-voters}
     */
    public String id() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    /**
     * @param id a name in a path
     * @return the setting, empty when unknown
     */
    public static Optional<ClusterSetting> fromId(String id) {
        for (ClusterSetting s : values()) {
            if (s.id().equals(id)) {
                return Optional.of(s);
            }
        }

        return Optional.empty();
    }

    /**
     * @param settings the settings
     * @return this setting's value in them
     */
    public long valueIn(ClusterSettingValues settings) {
        return switch (this) {
            case MAX_FRAME_BYTES -> settings.maxFrameBytes();
            case MAX_INFLIGHT_APPENDS -> settings.maxInflightAppends();
            case MIN_VOTERS -> settings.minVoters();
            case MAX_GROUPS -> settings.maxGroups();
        };
    }
}
