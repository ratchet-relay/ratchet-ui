package com.ratchetrelay.ui.model.audit;

import java.time.Instant;
import java.util.Optional;

/** Which audit events to read: newest first, a page at a time (by id). */
public final class AuditQuery {

    /** The largest page. */
    public static final int MAX_LIMIT = 100;

    private final Long userId;
    private final String action;
    private final AuditOutcome outcome;
    private final Instant from;
    private final Instant to;
    private final Long beforeId;
    private final int limit;
    private final Long clusterId;

    private AuditQuery(Builder b) {
        this.userId = b.userId;
        this.action = b.action;
        this.outcome = b.outcome;
        this.from = b.from;
        this.to = b.to;
        this.beforeId = b.beforeId;
        this.limit = Math.max(1, Math.min(MAX_LIMIT, b.limit));
        this.clusterId = b.clusterId;
    }

    /**
     * @return only events touching this cluster
     */
    public Optional<Long> clusterId() {
        return Optional.ofNullable(clusterId);
    }

    /**
     * @return a builder: every event, the newest page
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * @return only this user's events
     */
    public Optional<Long> userId() {
        return Optional.ofNullable(userId);
    }

    /**
     * @return only this action, or the actions under it when it ends with {@code .}
     */
    public Optional<String> action() {
        return Optional.ofNullable(action);
    }

    /**
     * @return only this outcome
     */
    public Optional<AuditOutcome> outcome() {
        return Optional.ofNullable(outcome);
    }

    /**
     * @return only events at or after this time
     */
    public Optional<Instant> from() {
        return Optional.ofNullable(from);
    }

    /**
     * @return only events before this time
     */
    public Optional<Instant> to() {
        return Optional.ofNullable(to);
    }

    /**
     * @return only events with a smaller id (the next page)
     */
    public Optional<Long> beforeId() {
        return Optional.ofNullable(beforeId);
    }

    /**
     * @return the page size, 1 to {@link #MAX_LIMIT}
     */
    public int limit() {
        return limit;
    }

    /** Builds an {@link AuditQuery}. */
    public static final class Builder {

        private Long clusterId;

        /**
         * @param value only events touching this cluster; null for all
         * @return this builder
         */
        public Builder clusterId(Long value) {
            this.clusterId = value;
            return this;
        }

        private Long userId;
        private String action;
        private AuditOutcome outcome;
        private Instant from;
        private Instant to;
        private Long beforeId;
        private int limit = MAX_LIMIT;

        private Builder() {}

        /**
         * @param value only this user's events
         * @return this builder
         */
        public Builder userId(Long value) {
            this.userId = value;
            return this;
        }

        /**
         * @param value only this action, or a prefix ending with {@code .}
         * @return this builder
         */
        public Builder action(String value) {
            this.action = value;
            return this;
        }

        /**
         * @param value only this outcome
         * @return this builder
         */
        public Builder outcome(AuditOutcome value) {
            this.outcome = value;
            return this;
        }

        /**
         * @param value at or after
         * @return this builder
         */
        public Builder from(Instant value) {
            this.from = value;
            return this;
        }

        /**
         * @param value before
         * @return this builder
         */
        public Builder to(Instant value) {
            this.to = value;
            return this;
        }

        /**
         * @param value ids below this one
         * @return this builder
         */
        public Builder beforeId(Long value) {
            this.beforeId = value;
            return this;
        }

        /**
         * @param value the page size, kept within 1 to {@link #MAX_LIMIT}
         * @return this builder
         */
        public Builder limit(int value) {
            this.limit = value;
            return this;
        }

        /**
         * @return the query
         */
        public AuditQuery build() {
            return new AuditQuery(this);
        }
    }
}
