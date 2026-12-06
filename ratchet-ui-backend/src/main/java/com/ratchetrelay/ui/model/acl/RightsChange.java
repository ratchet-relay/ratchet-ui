package com.ratchetrelay.ui.model.acl;

import java.time.Instant;
import java.util.Objects;

/**
 * A session's rights on a cluster were found to have shrunk ({@link Rights#lostAgainst}) since the
 * browser last read {@code /me} there.
 */
public final class RightsChange {

    private final long clusterId;
    private final Instant at;

    /**
     * @param clusterId the cluster
     * @param at when the loss was found
     */
    public RightsChange(long clusterId, Instant at) {
        this.clusterId = clusterId;
        this.at = Objects.requireNonNull(at, "at");
    }

    /**
     * @return the cluster
     */
    public long clusterId() {
        return clusterId;
    }

    /**
     * @return when the loss was found
     */
    public Instant at() {
        return at;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof RightsChange c && c.clusterId == clusterId && c.at.equals(at);
    }

    @Override
    public int hashCode() {
        return Long.hashCode(clusterId) * 31 + at.hashCode();
    }

    @Override
    public String toString() {
        return "RightsChange{cluster " + clusterId + ", at " + at + "}";
    }
}
