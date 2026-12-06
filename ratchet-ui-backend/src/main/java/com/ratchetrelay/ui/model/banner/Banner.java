package com.ratchetrelay.ui.model.banner;

import java.time.Instant;
import java.util.Objects;

/**
 * A banner every page of the browser shows (u5.md section 8): today, a cluster's intermediate CA
 * ending soon or ended.
 */
public final class Banner {

    private final BannerKind kind;
    private final long clusterId;
    private final String clusterName;
    private final Instant notAfter;
    private final long daysLeft;
    private final boolean waitingKey;
    private final boolean canAct;

    private Banner(Builder b) {
        this.kind = Objects.requireNonNull(b.kind, "kind");
        this.clusterId = b.clusterId;
        this.clusterName = Objects.requireNonNull(b.clusterName, "clusterName");
        this.notAfter = Objects.requireNonNull(b.notAfter, "notAfter");
        this.daysLeft = b.daysLeft;
        this.waitingKey = b.waitingKey;
        this.canAct = b.canAct;
    }

    /**
     * @return a builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * @return what it tells
     */
    public BannerKind kind() {
        return kind;
    }

    /**
     * @return the cluster
     */
    public long clusterId() {
        return clusterId;
    }

    /**
     * @return the cluster's name
     */
    public String clusterName() {
        return clusterName;
    }

    /**
     * @return the end of the intermediate's validity
     */
    public Instant notAfter() {
        return notAfter;
    }

    /**
     * @return whole days left, 0 on the last day and once ended
     */
    public long daysLeft() {
        return daysLeft;
    }

    /**
     * @return whether a new key and CSR already wait for the operator
     */
    public boolean waitingKey() {
        return waitingKey;
    }

    /**
     * @return whether the reader can rekey and upload (a current proof of admin on {@code *} there,
     *     or the creator of a pending cluster)
     */
    public boolean canAct() {
        return canAct;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Banner b
                && b.kind == kind
                && b.clusterId == clusterId
                && b.clusterName.equals(clusterName)
                && b.notAfter.equals(notAfter)
                && b.daysLeft == daysLeft
                && b.waitingKey == waitingKey
                && b.canAct == canAct;
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, clusterId, clusterName, notAfter, daysLeft, waitingKey, canAct);
    }

    @Override
    public String toString() {
        return "Banner{" + kind.id() + ", " + clusterName + ", " + notAfter + "}";
    }

    /** Builds a {@link Banner}. */
    public static final class Builder {

        private BannerKind kind;
        private long clusterId;
        private String clusterName;
        private Instant notAfter;
        private long daysLeft;
        private boolean waitingKey;
        private boolean canAct;

        private Builder() {}

        /**
         * @param value what it tells
         * @return this builder
         */
        public Builder kind(BannerKind value) {
            this.kind = value;
            return this;
        }

        /**
         * @param value the cluster
         * @return this builder
         */
        public Builder clusterId(long value) {
            this.clusterId = value;
            return this;
        }

        /**
         * @param value the cluster's name
         * @return this builder
         */
        public Builder clusterName(String value) {
            this.clusterName = value;
            return this;
        }

        /**
         * @param value the end of validity
         * @return this builder
         */
        public Builder notAfter(Instant value) {
            this.notAfter = value;
            return this;
        }

        /**
         * @param value whole days left
         * @return this builder
         */
        public Builder daysLeft(long value) {
            this.daysLeft = value;
            return this;
        }

        /**
         * @param value whether a new key waits
         * @return this builder
         */
        public Builder waitingKey(boolean value) {
            this.waitingKey = value;
            return this;
        }

        /**
         * @param value whether the reader can act
         * @return this builder
         */
        public Builder canAct(boolean value) {
            this.canAct = value;
            return this;
        }

        /**
         * @return the banner
         */
        public Banner build() {
            return new Banner(this);
        }
    }
}
