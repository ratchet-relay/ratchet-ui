package com.ratchetrelay.ui.event;

/**
 * Published (a Spring application event) after a user's certificate for a cluster was replaced or
 * deleted, once committed: that user's clients for the cluster close in every session, and cached
 * rights go.
 */
public final class CertificateChangedEvent {

    private final long userId;
    private final long clusterId;

    /**
     * @param userId the user
     * @param clusterId the cluster
     */
    public CertificateChangedEvent(long userId, long clusterId) {
        this.userId = userId;
        this.clusterId = clusterId;
    }

    /**
     * @return the user
     */
    public long userId() {
        return userId;
    }

    /**
     * @return the cluster
     */
    public long clusterId() {
        return clusterId;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof CertificateChangedEvent e
                && e.userId == userId
                && e.clusterId == clusterId;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(userId) * 31 + Long.hashCode(clusterId);
    }

    @Override
    public String toString() {
        return "CertificateChangedEvent{user " + userId + ", cluster " + clusterId + "}";
    }
}
