package com.ratchetrelay.ui.model.pending;

import com.ratchetrelay.ui.model.acl.RightsChange;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * What waits on a user (the pending indicator, u4.md section 6, u5.md section 8): registrations to
 * approve and the user's own pending clusters waiting on a signed chain (UI admins only), and the
 * clusters where the session's rights shrank.
 */
public final class PendingActions {

    private final Integer registrations;
    private final List<ChangedCluster> rightsChanged;
    private final List<PendingCluster> pendingClusters;

    private PendingActions(Builder b) {
        this.registrations = b.registrations;
        this.rightsChanged = List.copyOf(b.rightsChanged);
        this.pendingClusters = b.pendingClusters == null ? null : List.copyOf(b.pendingClusters);
    }

    /**
     * @return a builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * @return the users waiting for approval; empty when the user is not a UI admin
     */
    public OptionalInt registrations() {
        return registrations == null ? OptionalInt.empty() : OptionalInt.of(registrations);
    }

    /**
     * @return the clusters where the session's rights shrank, by cluster id
     */
    public List<ChangedCluster> rightsChanged() {
        return rightsChanged;
    }

    /**
     * @return the user's own pending clusters waiting on a signed chain; empty when the user is not
     *     a UI admin
     */
    public Optional<List<PendingCluster>> pendingClusters() {
        return Optional.ofNullable(pendingClusters);
    }

    /**
     * @return how many things wait: registrations and clusters
     */
    public int total() {
        return (registrations == null ? 0 : registrations)
                + rightsChanged.size()
                + (pendingClusters == null ? 0 : pendingClusters.size());
    }

    @Override
    public String toString() {
        return "PendingActions{registrations "
                + registrations
                + ", rights changed "
                + rightsChanged
                + ", pending clusters "
                + pendingClusters
                + "}";
    }

    /** A pending cluster of the user's, waiting on the operator's signed chain. */
    public static final class PendingCluster {

        private final long clusterId;
        private final String clusterName;
        private final Instant waitingSince;

        /**
         * @param clusterId the cluster
         * @param clusterName its name
         * @param waitingSince since when its key and CSR wait (the cluster's creation when no key
         *     waits)
         */
        public PendingCluster(long clusterId, String clusterName, Instant waitingSince) {
            this.clusterId = clusterId;
            this.clusterName = Objects.requireNonNull(clusterName, "clusterName");
            this.waitingSince = Objects.requireNonNull(waitingSince, "waitingSince");
        }

        /**
         * @return the cluster
         */
        public long clusterId() {
            return clusterId;
        }

        /**
         * @return its name
         */
        public String clusterName() {
            return clusterName;
        }

        /**
         * @return since when it waits
         */
        public Instant waitingSince() {
            return waitingSince;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof PendingCluster p
                    && p.clusterId == clusterId
                    && p.clusterName.equals(clusterName)
                    && p.waitingSince.equals(waitingSince);
        }

        @Override
        public int hashCode() {
            return Objects.hash(clusterId, clusterName, waitingSince);
        }

        @Override
        public String toString() {
            return clusterName + " since " + waitingSince;
        }
    }

    /** A cluster where the rights shrank, with its name. */
    public static final class ChangedCluster {

        private final RightsChange change;
        private final String clusterName;

        /**
         * @param change the mark
         * @param clusterName the cluster's name
         */
        public ChangedCluster(RightsChange change, String clusterName) {
            this.change = Objects.requireNonNull(change, "change");
            this.clusterName = Objects.requireNonNull(clusterName, "clusterName");
        }

        /**
         * @return the mark
         */
        public RightsChange change() {
            return change;
        }

        /**
         * @return the cluster's name
         */
        public String clusterName() {
            return clusterName;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof ChangedCluster c
                    && c.change.equals(change)
                    && c.clusterName.equals(clusterName);
        }

        @Override
        public int hashCode() {
            return change.hashCode() * 31 + clusterName.hashCode();
        }

        @Override
        public String toString() {
            return clusterName + " " + change;
        }
    }

    /** Builds {@link PendingActions}. */
    public static final class Builder {

        private Integer registrations;
        private List<ChangedCluster> rightsChanged = new ArrayList<>();
        private List<PendingCluster> pendingClusters;

        private Builder() {}

        /**
         * @param value the users waiting for approval (UI admins only)
         * @return this builder
         */
        public Builder registrations(int value) {
            this.registrations = value;
            return this;
        }

        /**
         * @param value the clusters where the rights shrank
         * @return this builder
         */
        public Builder rightsChanged(List<ChangedCluster> value) {
            this.rightsChanged = value;
            return this;
        }

        /**
         * @param value the user's pending clusters waiting on a signed chain (UI admins only)
         * @return this builder
         */
        public Builder pendingClusters(List<PendingCluster> value) {
            this.pendingClusters = value;
            return this;
        }

        /**
         * @return the pending actions
         */
        public PendingActions build() {
            return new PendingActions(this);
        }
    }
}
