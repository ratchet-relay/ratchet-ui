package com.ratchetrelay.ui.node;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** One node of a cluster, as the node list gives it (no leader flag: the SDK has none). */
public final class NodeView {

    private final int id;
    private final String address;
    private final boolean voting;
    private final boolean readOnly;
    private final boolean answering;
    private final NodeHealthView health;
    private final Duration healthReportAge;

    private NodeView(Builder b) {
        this.id = b.id;
        this.address = Objects.requireNonNull(b.address, "address");
        this.voting = b.voting;
        this.readOnly = b.readOnly;
        this.answering = b.answering;
        this.health = Objects.requireNonNull(b.health, "health");
        this.healthReportAge = b.healthReportAge;
    }

    /**
     * @param id the node's id
     * @param address the address it advertises, {@code host:port}
     * @return a builder
     */
    public static Builder builder(int id, String address) {
        return new Builder(id, address);
    }

    /**
     * @return the node's id
     */
    public int id() {
        return id;
    }

    /**
     * @return the address it advertises, {@code host:port}
     */
    public String address() {
        return address;
    }

    /**
     * @return whether it votes
     */
    public boolean voting() {
        return voting;
    }

    /**
     * @return whether it is a read-only member
     */
    public boolean readOnly() {
        return readOnly;
    }

    /**
     * @return whether it is the node that answered the list
     */
    public boolean answering() {
        return answering;
    }

    /**
     * @return its last reported health
     */
    public NodeHealthView health() {
        return health;
    }

    /**
     * @return how old that report is, empty when none came yet
     */
    public Optional<Duration> healthReportAge() {
        return Optional.ofNullable(healthReportAge);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof NodeView n
                && n.id == id
                && n.address.equals(address)
                && n.voting == voting
                && n.readOnly == readOnly
                && n.answering == answering
                && n.health.equals(health)
                && Objects.equals(n.healthReportAge, healthReportAge);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, address, voting, readOnly, answering, health, healthReportAge);
    }

    @Override
    public String toString() {
        return "NodeView{" + id + " " + address + " " + health.state() + "}";
    }

    /** Builds {@link NodeView}. */
    public static final class Builder {

        private final int id;
        private final String address;
        private boolean voting;
        private boolean readOnly;
        private boolean answering;
        private NodeHealthView health = new NodeHealthView("UNKNOWN", List.of(), 0);
        private Duration healthReportAge;

        private Builder(int id, String address) {
            this.id = id;
            this.address = address;
        }

        /**
         * @param value whether it votes
         * @return this builder
         */
        public Builder voting(boolean value) {
            this.voting = value;
            return this;
        }

        /**
         * @param value whether it is read-only
         * @return this builder
         */
        public Builder readOnly(boolean value) {
            this.readOnly = value;
            return this;
        }

        /**
         * @param value whether it answered the list
         * @return this builder
         */
        public Builder answering(boolean value) {
            this.answering = value;
            return this;
        }

        /**
         * @param value its health
         * @return this builder
         */
        public Builder health(NodeHealthView value) {
            this.health = value;
            return this;
        }

        /**
         * @param value the report's age, or null for none
         * @return this builder
         */
        public Builder healthReportAge(Duration value) {
            this.healthReportAge = value;
            return this;
        }

        /**
         * @return the node
         */
        public NodeView build() {
            return new NodeView(this);
        }
    }
}
