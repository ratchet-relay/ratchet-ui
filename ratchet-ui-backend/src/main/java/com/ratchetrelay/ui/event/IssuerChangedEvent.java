package com.ratchetrelay.ui.event;

/**
 * Published (a Spring application event) after a cluster's issuer changed, once committed: a signed
 * chain was taken (a first one, or a rekey's that replaced the old intermediate). Every client of
 * the cluster closes; the next call builds one under the new intermediate.
 */
public final class IssuerChangedEvent {

    private final long clusterId;

    /**
     * @param clusterId the cluster
     */
    public IssuerChangedEvent(long clusterId) {
        this.clusterId = clusterId;
    }

    /**
     * @return the cluster
     */
    public long clusterId() {
        return clusterId;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof IssuerChangedEvent e && e.clusterId == clusterId;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(clusterId);
    }

    @Override
    public String toString() {
        return "IssuerChangedEvent{" + clusterId + "}";
    }
}
