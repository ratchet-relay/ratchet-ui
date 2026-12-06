package com.ratchetrelay.ui.model.node;

import java.util.Objects;

/** The cluster-wide settings, as the node list carries them. */
public final class ClusterSettingValues {

    private final long maxFrameBytes;
    private final int maxInflightAppends;
    private final int minVoters;
    private final int maxGroups;

    /**
     * @param maxFrameBytes the largest frame
     * @param maxInflightAppends appends in flight per follower
     * @param minVoters the fewest voters the cluster keeps
     * @param maxGroups the most data groups
     */
    public ClusterSettingValues(
            long maxFrameBytes, int maxInflightAppends, int minVoters, int maxGroups) {
        this.maxFrameBytes = maxFrameBytes;
        this.maxInflightAppends = maxInflightAppends;
        this.minVoters = minVoters;
        this.maxGroups = maxGroups;
    }

    /**
     * @return the largest frame, in bytes
     */
    public long maxFrameBytes() {
        return maxFrameBytes;
    }

    /**
     * @return appends in flight per follower
     */
    public int maxInflightAppends() {
        return maxInflightAppends;
    }

    /**
     * @return the fewest voters the cluster keeps
     */
    public int minVoters() {
        return minVoters;
    }

    /**
     * @return the most data groups
     */
    public int maxGroups() {
        return maxGroups;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ClusterSettingValues s
                && s.maxFrameBytes == maxFrameBytes
                && s.maxInflightAppends == maxInflightAppends
                && s.minVoters == minVoters
                && s.maxGroups == maxGroups;
    }

    @Override
    public int hashCode() {
        return Objects.hash(maxFrameBytes, maxInflightAppends, minVoters, maxGroups);
    }

    @Override
    public String toString() {
        return "ClusterSettingValues{frame "
                + maxFrameBytes
                + ", inflight "
                + maxInflightAppends
                + ", min voters "
                + minVoters
                + ", max groups "
                + maxGroups
                + "}";
    }
}
