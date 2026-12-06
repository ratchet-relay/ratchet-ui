package com.ratchetrelay.ui.model.node;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** One data group: its members by node id, its leader, its size and its state. */
public final class DataGroup {

    private final String name;
    private final boolean clusterGroup;
    private final boolean defaultGroup;
    private final Integer leader;
    private final List<Integer> members;
    private final List<Integer> voters;
    private final List<Integer> learners;
    private final long topicCount;
    private final long txlogBytes;
    private final String zoneFilter;
    private final List<String> tagFilters;
    private final boolean degraded;
    private final boolean hostedByAnsweringNode;
    private final boolean transferRunning;

    private DataGroup(Builder b) {
        this.name = Objects.requireNonNull(b.name, "name");
        this.clusterGroup = b.clusterGroup;
        this.defaultGroup = b.defaultGroup;
        this.leader = b.leader;
        this.members = List.copyOf(b.members);
        this.voters = List.copyOf(b.voters);
        this.learners = List.copyOf(b.learners);
        this.topicCount = b.topicCount;
        this.txlogBytes = b.txlogBytes;
        this.zoneFilter = b.zoneFilter;
        this.tagFilters = List.copyOf(b.tagFilters);
        this.degraded = b.degraded;
        this.hostedByAnsweringNode = b.hostedByAnsweringNode;
        this.transferRunning = b.transferRunning;
    }

    /**
     * @param name the group's name
     * @return a builder
     */
    public static Builder builder(String name) {
        return new Builder(name);
    }

    /**
     * @return the group's name
     */
    public String name() {
        return name;
    }

    /**
     * @return whether it is the cluster group
     */
    public boolean clusterGroup() {
        return clusterGroup;
    }

    /**
     * @return whether it is the default data group
     */
    public boolean defaultGroup() {
        return defaultGroup;
    }

    /**
     * @return the leader's node id, empty while it has none
     */
    public Optional<Integer> leader() {
        return Optional.ofNullable(leader);
    }

    /**
     * @return the members' node ids
     */
    public List<Integer> members() {
        return members;
    }

    /**
     * @return the voters' node ids
     */
    public List<Integer> voters() {
        return voters;
    }

    /**
     * @return the learners' node ids
     */
    public List<Integer> learners() {
        return learners;
    }

    /**
     * @return how many topics it holds
     */
    public long topicCount() {
        return topicCount;
    }

    /**
     * @return the size of its transaction log, in bytes
     */
    public long txlogBytes() {
        return txlogBytes;
    }

    /**
     * @return the zone its members are placed in, if any
     */
    public Optional<String> zoneFilter() {
        return Optional.ofNullable(zoneFilter);
    }

    /**
     * @return the tags its members must have
     */
    public List<String> tagFilters() {
        return tagFilters;
    }

    /**
     * @return whether it has fewer members than it wants
     */
    public boolean degraded() {
        return degraded;
    }

    /**
     * @return whether the node that answered hosts it
     */
    public boolean hostedByAnsweringNode() {
        return hostedByAnsweringNode;
    }

    /**
     * @return whether a leader transfer is running
     */
    public boolean transferRunning() {
        return transferRunning;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof DataGroup g
                && g.name.equals(name)
                && g.clusterGroup == clusterGroup
                && g.defaultGroup == defaultGroup
                && Objects.equals(g.leader, leader)
                && g.members.equals(members)
                && g.voters.equals(voters)
                && g.learners.equals(learners)
                && g.topicCount == topicCount
                && g.txlogBytes == txlogBytes
                && Objects.equals(g.zoneFilter, zoneFilter)
                && g.tagFilters.equals(tagFilters)
                && g.degraded == degraded
                && g.hostedByAnsweringNode == hostedByAnsweringNode
                && g.transferRunning == transferRunning;
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, leader, members, voters, learners, topicCount, txlogBytes);
    }

    @Override
    public String toString() {
        return "DataGroup{" + name + ", leader " + leader + ", members " + members + "}";
    }

    /** Builds {@link DataGroup}. */
    public static final class Builder {

        private final String name;
        private boolean clusterGroup;
        private boolean defaultGroup;
        private Integer leader;
        private List<Integer> members = List.of();
        private List<Integer> voters = List.of();
        private List<Integer> learners = List.of();
        private long topicCount;
        private long txlogBytes;
        private String zoneFilter;
        private List<String> tagFilters = List.of();
        private boolean degraded;
        private boolean hostedByAnsweringNode;
        private boolean transferRunning;

        private Builder(String name) {
            this.name = name;
        }

        /**
         * @param value whether it is the cluster group
         * @return this builder
         */
        public Builder clusterGroup(boolean value) {
            this.clusterGroup = value;
            return this;
        }

        /**
         * @param value whether it is the default data group
         * @return this builder
         */
        public Builder defaultGroup(boolean value) {
            this.defaultGroup = value;
            return this;
        }

        /**
         * @param value the leader's node id, or null
         * @return this builder
         */
        public Builder leader(Integer value) {
            this.leader = value;
            return this;
        }

        /**
         * @param value the members' node ids
         * @return this builder
         */
        public Builder members(List<Integer> value) {
            this.members = value;
            return this;
        }

        /**
         * @param value the voters' node ids
         * @return this builder
         */
        public Builder voters(List<Integer> value) {
            this.voters = value;
            return this;
        }

        /**
         * @param value the learners' node ids
         * @return this builder
         */
        public Builder learners(List<Integer> value) {
            this.learners = value;
            return this;
        }

        /**
         * @param value how many topics it holds
         * @return this builder
         */
        public Builder topicCount(long value) {
            this.topicCount = value;
            return this;
        }

        /**
         * @param value the transaction log's size, in bytes
         * @return this builder
         */
        public Builder txlogBytes(long value) {
            this.txlogBytes = value;
            return this;
        }

        /**
         * @param value the zone, or null
         * @return this builder
         */
        public Builder zoneFilter(String value) {
            this.zoneFilter = value;
            return this;
        }

        /**
         * @param value the tags
         * @return this builder
         */
        public Builder tagFilters(List<String> value) {
            this.tagFilters = value;
            return this;
        }

        /**
         * @param value whether it is degraded
         * @return this builder
         */
        public Builder degraded(boolean value) {
            this.degraded = value;
            return this;
        }

        /**
         * @param value whether the answering node hosts it
         * @return this builder
         */
        public Builder hostedByAnsweringNode(boolean value) {
            this.hostedByAnsweringNode = value;
            return this;
        }

        /**
         * @param value whether a leader transfer is running
         * @return this builder
         */
        public Builder transferRunning(boolean value) {
            this.transferRunning = value;
            return this;
        }

        /**
         * @return the group
         */
        public DataGroup build() {
            return new DataGroup(this);
        }
    }
}
