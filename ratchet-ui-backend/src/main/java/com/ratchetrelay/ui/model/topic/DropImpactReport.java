package com.ratchetrelay.ui.model.topic;

import java.util.Objects;
import java.util.Optional;

/** What dropping a topic removes, or removed: the answer of a dry run and of the drop. */
public final class DropImpactReport {

    private final long topicId;
    private final int partitions;
    private final long messageCount;
    private final long bytes;
    private final long aclRules;
    private final long activeConsumers;
    private final long cursors;
    private final long stagedTransactions;
    private final long preparedTransactions;
    private final String droppedGroup;
    private final long droppedGroupBytes;

    private DropImpactReport(Builder b) {
        this.topicId = b.topicId;
        this.partitions = b.partitions;
        this.messageCount = b.messageCount;
        this.bytes = b.bytes;
        this.aclRules = b.aclRules;
        this.activeConsumers = b.activeConsumers;
        this.cursors = b.cursors;
        this.stagedTransactions = b.stagedTransactions;
        this.preparedTransactions = b.preparedTransactions;
        this.droppedGroup = b.droppedGroup;
        this.droppedGroupBytes = b.droppedGroupBytes;
    }

    /**
     * @param topicId the topic's id
     * @return a builder
     */
    public static Builder builder(long topicId) {
        return new Builder(topicId);
    }

    /**
     * @return the topic's id
     */
    public long topicId() {
        return topicId;
    }

    /**
     * @return how many partitions
     */
    public int partitions() {
        return partitions;
    }

    /**
     * @return how many messages
     */
    public long messageCount() {
        return messageCount;
    }

    /**
     * @return how many bytes
     */
    public long bytes() {
        return bytes;
    }

    /**
     * @return how many ACL rules name it exactly
     */
    public long aclRules() {
        return aclRules;
    }

    /**
     * @return how many consumers are attached
     */
    public long activeConsumers() {
        return activeConsumers;
    }

    /**
     * @return how many subscription cursors
     */
    public long cursors() {
        return cursors;
    }

    /**
     * @return how many open transactions hold its messages
     */
    public long stagedTransactions() {
        return stagedTransactions;
    }

    /**
     * @return how many prepared transactions hold its messages
     */
    public long preparedTransactions() {
        return preparedTransactions;
    }

    /**
     * @return the data group dropped with it (its last topic), empty for none
     */
    public Optional<String> droppedGroup() {
        return Optional.ofNullable(droppedGroup);
    }

    /**
     * @return the bytes of that group's transaction log
     */
    public long droppedGroupBytes() {
        return droppedGroupBytes;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof DropImpactReport d
                && d.topicId == topicId
                && d.partitions == partitions
                && d.messageCount == messageCount
                && d.bytes == bytes
                && d.aclRules == aclRules
                && d.activeConsumers == activeConsumers
                && d.cursors == cursors
                && d.stagedTransactions == stagedTransactions
                && d.preparedTransactions == preparedTransactions
                && Objects.equals(d.droppedGroup, droppedGroup)
                && d.droppedGroupBytes == droppedGroupBytes;
    }

    @Override
    public int hashCode() {
        return Objects.hash(topicId, messageCount, bytes, droppedGroup);
    }

    @Override
    public String toString() {
        return "DropImpactReport{topic " + topicId + ", " + messageCount + " messages}";
    }

    /** Builds {@link DropImpactReport}. */
    public static final class Builder {

        private final long topicId;
        private int partitions;
        private long messageCount;
        private long bytes;
        private long aclRules;
        private long activeConsumers;
        private long cursors;
        private long stagedTransactions;
        private long preparedTransactions;
        private String droppedGroup;
        private long droppedGroupBytes;

        private Builder(long topicId) {
            this.topicId = topicId;
        }

        /**
         * @param value how many partitions
         * @return this builder
         */
        public Builder partitions(int value) {
            this.partitions = value;
            return this;
        }

        /**
         * @param value how many messages
         * @return this builder
         */
        public Builder messageCount(long value) {
            this.messageCount = value;
            return this;
        }

        /**
         * @param value how many bytes
         * @return this builder
         */
        public Builder bytes(long value) {
            this.bytes = value;
            return this;
        }

        /**
         * @param value how many ACL rules name it exactly
         * @return this builder
         */
        public Builder aclRules(long value) {
            this.aclRules = value;
            return this;
        }

        /**
         * @param value how many consumers are attached
         * @return this builder
         */
        public Builder activeConsumers(long value) {
            this.activeConsumers = value;
            return this;
        }

        /**
         * @param value how many subscription cursors
         * @return this builder
         */
        public Builder cursors(long value) {
            this.cursors = value;
            return this;
        }

        /**
         * @param staged open transactions holding its messages
         * @param prepared prepared transactions holding its messages
         * @return this builder
         */
        public Builder transactions(long staged, long prepared) {
            this.stagedTransactions = staged;
            this.preparedTransactions = prepared;
            return this;
        }

        /**
         * @param group the data group dropped with it, null for none
         * @param groupBytes that group's transaction log bytes
         * @return this builder
         */
        public Builder droppedGroup(String group, long groupBytes) {
            this.droppedGroup = group;
            this.droppedGroupBytes = groupBytes;
            return this;
        }

        /**
         * @return the impact
         */
        public DropImpactReport build() {
            return new DropImpactReport(this);
        }
    }
}
