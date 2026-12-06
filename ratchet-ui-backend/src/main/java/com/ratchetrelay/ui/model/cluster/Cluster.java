package com.ratchetrelay.ui.model.cluster;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A cluster entry as stored: its id, mode, state, the checked definition (the server identity set
 * once the cluster is active), and who and when.
 */
public final class Cluster {

    private final long id;
    private final String name;
    private final ClusterMode mode;
    private final ClusterState state;
    private final List<String> nodes;
    private final String serverCa;
    private final String serverIdentity;
    private final List<AddressMapping> addressMap;
    private final Long createdBy;
    private final Instant createdAt;
    private final Instant updatedAt;

    private Cluster(Builder b) {
        this.id = b.id;
        this.name = Objects.requireNonNull(b.name, "name");
        this.mode = Objects.requireNonNull(b.mode, "mode");
        this.state = Objects.requireNonNull(b.state, "state");
        this.nodes = List.copyOf(b.nodes);
        this.serverCa = Objects.requireNonNull(b.serverCa, "serverCa");
        this.serverIdentity = b.serverIdentity;

        if (state == ClusterState.ACTIVE && serverIdentity == null) {
            throw new IllegalArgumentException("an active cluster needs its server identity");
        }

        this.addressMap = List.copyOf(b.addressMap);
        this.createdBy = b.createdBy;
        this.createdAt = Objects.requireNonNull(b.createdAt, "createdAt");
        this.updatedAt = Objects.requireNonNull(b.updatedAt, "updatedAt");
    }

    /**
     * @return a builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * @return a builder holding this cluster's values
     */
    public Builder toBuilder() {
        return new Builder()
                .id(id)
                .name(name)
                .mode(mode)
                .state(state)
                .nodes(nodes)
                .serverCa(serverCa)
                .serverIdentity(serverIdentity)
                .addressMap(addressMap)
                .createdBy(createdBy)
                .createdAt(createdAt)
                .updatedAt(updatedAt);
    }

    /**
     * @return the id; 0 before it is stored
     */
    public long id() {
        return id;
    }

    /**
     * @return the name
     */
    public String name() {
        return name;
    }

    /**
     * @return the mode
     */
    public ClusterMode mode() {
        return mode;
    }

    /**
     * @return the state
     */
    public ClusterState state() {
        return state;
    }

    /**
     * @return whether it is pending
     */
    public boolean isPending() {
        return state == ClusterState.PENDING;
    }

    /**
     * @return the nodes, {@code host:port}, in order
     */
    public List<String> nodes() {
        return nodes;
    }

    /**
     * @return the server CA, PEM
     */
    public String serverCa() {
        return serverCa;
    }

    /**
     * @return the identity a node must present, a SPIFFE pattern; always there on an active
     *     cluster, empty on a pending one whose trust domain is not known yet
     */
    public Optional<String> serverIdentity() {
        return Optional.ofNullable(serverIdentity);
    }

    /**
     * @return the address map
     */
    public List<AddressMapping> addressMap() {
        return addressMap;
    }

    /**
     * @return the user who added it, empty once that user is gone
     */
    public Optional<Long> createdBy() {
        return Optional.ofNullable(createdBy);
    }

    /**
     * @return when it was added
     */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * @return when it last changed
     */
    public Instant updatedAt() {
        return updatedAt;
    }

    @Override
    public String toString() {
        return "Cluster{"
                + id
                + " "
                + name
                + ", "
                + mode.id()
                + ", "
                + state.id()
                + ", "
                + nodes
                + "}";
    }

    /** Builds a {@link Cluster}. */
    public static final class Builder {

        private long id;
        private String name;
        private ClusterMode mode;
        private ClusterState state = ClusterState.ACTIVE;
        private List<String> nodes = new ArrayList<>();
        private String serverCa;
        private String serverIdentity;
        private List<AddressMapping> addressMap = new ArrayList<>();
        private Long createdBy;
        private Instant createdAt;
        private Instant updatedAt;

        private Builder() {}

        /**
         * @param value the id
         * @return this builder
         */
        public Builder id(long value) {
            this.id = value;
            return this;
        }

        /**
         * @param value the name
         * @return this builder
         */
        public Builder name(String value) {
            this.name = value;
            return this;
        }

        /**
         * @param value the mode
         * @return this builder
         */
        public Builder mode(ClusterMode value) {
            this.mode = value;
            return this;
        }

        /**
         * @param value the state ({@link ClusterState#ACTIVE} when not set)
         * @return this builder
         */
        public Builder state(ClusterState value) {
            this.state = value;
            return this;
        }

        /**
         * @param value the nodes
         * @return this builder
         */
        public Builder nodes(List<String> value) {
            this.nodes = new ArrayList<>(value);
            return this;
        }

        /**
         * @param value the server CA, PEM
         * @return this builder
         */
        public Builder serverCa(String value) {
            this.serverCa = value;
            return this;
        }

        /**
         * @param value the server identity pattern; null only on a pending cluster
         * @return this builder
         */
        public Builder serverIdentity(String value) {
            this.serverIdentity = value;
            return this;
        }

        /**
         * @param value the address map
         * @return this builder
         */
        public Builder addressMap(List<AddressMapping> value) {
            this.addressMap = new ArrayList<>(value);
            return this;
        }

        /**
         * @param value who added it, or null
         * @return this builder
         */
        public Builder createdBy(Long value) {
            this.createdBy = value;
            return this;
        }

        /**
         * @param value when it was added
         * @return this builder
         */
        public Builder createdAt(Instant value) {
            this.createdAt = value;
            return this;
        }

        /**
         * @param value when it last changed
         * @return this builder
         */
        public Builder updatedAt(Instant value) {
            this.updatedAt = value;
            return this;
        }

        /**
         * @return the cluster
         */
        public Cluster build() {
            return new Cluster(this);
        }
    }
}
