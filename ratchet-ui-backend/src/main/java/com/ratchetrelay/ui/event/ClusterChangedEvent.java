package com.ratchetrelay.ui.event;

/**
 * Published (a Spring application event) after a cluster entry was changed or removed, once
 * committed: every client of the cluster closes, and cached rights go.
 */
public final class ClusterChangedEvent {

    private final long clusterId;
    private final boolean removed;

    /**
     * @param clusterId the cluster
     * @param removed true when it was removed
     */
    public ClusterChangedEvent(long clusterId, boolean removed) {
        this.clusterId = clusterId;
        this.removed = removed;
    }

    /**
     * @return the cluster
     */
    public long clusterId() {
        return clusterId;
    }

    /**
     * @return whether it was removed
     */
    public boolean removed() {
        return removed;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ClusterChangedEvent e
                && e.clusterId == clusterId
                && e.removed == removed;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(clusterId) * 2 + (removed ? 1 : 0);
    }

    @Override
    public String toString() {
        return "ClusterChangedEvent{" + clusterId + (removed ? ", removed" : "") + "}";
    }
}
