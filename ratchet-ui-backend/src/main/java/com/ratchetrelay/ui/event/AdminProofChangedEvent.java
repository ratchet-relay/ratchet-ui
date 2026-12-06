package com.ratchetrelay.ui.event;

/**
 * Published (a Spring application event) when a user's stored proof of admin on {@code *} for a
 * cluster flipped (an {@code ACL_LIST} as the user said otherwise than the stored proof): whether
 * the user is a UI admin is worked out again.
 */
public final class AdminProofChangedEvent {

    private final long userId;
    private final long clusterId;
    private final boolean admin;

    /**
     * @param userId the user
     * @param clusterId the cluster
     * @param admin the new proof
     */
    public AdminProofChangedEvent(long userId, long clusterId, boolean admin) {
        this.userId = userId;
        this.clusterId = clusterId;
        this.admin = admin;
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

    /**
     * @return whether the user is now proven admin on {@code *} there
     */
    public boolean admin() {
        return admin;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof AdminProofChangedEvent e
                && e.userId == userId
                && e.clusterId == clusterId
                && e.admin == admin;
    }

    @Override
    public int hashCode() {
        return (Long.hashCode(userId) * 31 + Long.hashCode(clusterId)) * 2 + (admin ? 1 : 0);
    }

    @Override
    public String toString() {
        return "AdminProofChangedEvent{user "
                + userId
                + ", cluster "
                + clusterId
                + ", "
                + admin
                + "}";
    }
}
