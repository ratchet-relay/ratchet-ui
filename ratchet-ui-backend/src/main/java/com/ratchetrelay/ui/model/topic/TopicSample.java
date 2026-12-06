package com.ratchetrelay.ui.model.topic;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * One committed message of a topic, read to show what it holds. The value is left out when it did
 * not fit the byte budget. The value is the message's data: it goes only into the sample's own
 * answer, never into a log, an audit row or a problem.
 */
public final class TopicSample {

    private final long sequence;
    private final Instant commitTime;
    private final String messageId;
    private final long valueSize;
    private final long schemaVersion;
    private final byte[] value;

    private TopicSample(Builder b) {
        this.sequence = b.sequence;
        this.commitTime = Objects.requireNonNull(b.commitTime, "commitTime");
        this.messageId = Objects.requireNonNull(b.messageId, "messageId");
        this.valueSize = b.valueSize;
        this.schemaVersion = b.schemaVersion;
        this.value = b.value == null ? null : b.value.clone();
    }

    /**
     * @param sequence the message's sequence
     * @param commitTime when it was committed
     * @param messageId its id
     * @return a builder
     */
    public static Builder builder(long sequence, Instant commitTime, String messageId) {
        return new Builder(sequence, commitTime, messageId);
    }

    /**
     * @return the message's sequence
     */
    public long sequence() {
        return sequence;
    }

    /**
     * @return when it was committed
     */
    public Instant commitTime() {
        return commitTime;
    }

    /**
     * @return its id
     */
    public String messageId() {
        return messageId;
    }

    /**
     * @return the value's size in bytes, also when the value was left out
     */
    public long valueSize() {
        return valueSize;
    }

    /**
     * @return the schema version, 0 for none
     */
    public long schemaVersion() {
        return schemaVersion;
    }

    /**
     * @return a copy of the value, empty when it did not fit the budget
     */
    public Optional<byte[]> value() {
        return Optional.ofNullable(value).map(byte[]::clone);
    }

    /** Never shows the value. */
    @Override
    public String toString() {
        return "TopicSample{sequence "
                + sequence
                + ", "
                + valueSize
                + " bytes"
                + (value == null ? ", value left out" : "")
                + "}";
    }

    /** Builds {@link TopicSample}. */
    public static final class Builder {

        private final long sequence;
        private final Instant commitTime;
        private final String messageId;
        private long valueSize;
        private long schemaVersion;
        private byte[] value;

        private Builder(long sequence, Instant commitTime, String messageId) {
            this.sequence = sequence;
            this.commitTime = commitTime;
            this.messageId = messageId;
        }

        /**
         * @param size the value's size in bytes
         * @return this builder
         */
        public Builder valueSize(long size) {
            this.valueSize = size;
            return this;
        }

        /**
         * @param version the schema version
         * @return this builder
         */
        public Builder schemaVersion(long version) {
            this.schemaVersion = version;
            return this;
        }

        /**
         * @param bytes the value, or null when left out (copied)
         * @return this builder
         */
        public Builder value(byte[] bytes) {
            this.value = bytes == null ? null : bytes.clone();
            return this;
        }

        /**
         * @return the sample
         */
        public TopicSample build() {
            return new TopicSample(this);
        }
    }
}
