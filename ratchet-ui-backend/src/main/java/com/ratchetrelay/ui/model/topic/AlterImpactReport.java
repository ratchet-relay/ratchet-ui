package com.ratchetrelay.ui.model.topic;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * What a settings change does to a topic, or did: the answer of a dry run and of the change. The
 * settings are named as the SDK names them ({@code RETENTION}, {@code MAX_MESSAGE_BYTES}, {@code
 * SEGMENT_BYTES}). A retention is in milliseconds: empty for the server's default, -1 for forever.
 */
public final class AlterImpactReport {

    /** A retention kept forever, in milliseconds. */
    public static final long FOREVER = -1;

    private final long topicId;
    private final long settingsVersion;
    private final List<String> changed;
    private final List<String> reductions;
    private final Long oldRetentionMs;
    private final Long newRetentionMs;
    private final long oldMaxMessageBytes;
    private final long newMaxMessageBytes;
    private final long oldSegmentBytes;
    private final long newSegmentBytes;
    private final long removedFiles;
    private final long removedBytes;
    private final long removedMessages;

    private AlterImpactReport(Builder b) {
        this.topicId = b.topicId;
        this.settingsVersion = b.settingsVersion;
        this.changed = List.copyOf(b.changed);
        this.reductions = List.copyOf(b.reductions);
        this.oldRetentionMs = b.oldRetentionMs;
        this.newRetentionMs = b.newRetentionMs;
        this.oldMaxMessageBytes = b.oldMaxMessageBytes;
        this.newMaxMessageBytes = b.newMaxMessageBytes;
        this.oldSegmentBytes = b.oldSegmentBytes;
        this.newSegmentBytes = b.newSegmentBytes;
        this.removedFiles = b.removedFiles;
        this.removedBytes = b.removedBytes;
        this.removedMessages = b.removedMessages;
    }

    /**
     * @param topicId the topic's id
     * @param settingsVersion the settings' version after the change
     * @return a builder
     */
    public static Builder builder(long topicId, long settingsVersion) {
        return new Builder(topicId, settingsVersion);
    }

    /**
     * @return the topic's id
     */
    public long topicId() {
        return topicId;
    }

    /**
     * @return the settings' version after the change
     */
    public long settingsVersion() {
        return settingsVersion;
    }

    /**
     * @return the settings it changes
     */
    public List<String> changed() {
        return changed;
    }

    /**
     * @return the settings whose change removes data now or may refuse messages
     */
    public List<String> reductions() {
        return reductions;
    }

    /**
     * @return the retention before, in milliseconds; empty for the server's default, -1 forever
     */
    public Optional<Long> oldRetentionMs() {
        return Optional.ofNullable(oldRetentionMs);
    }

    /**
     * @return the retention after, in milliseconds; empty for the server's default, -1 forever
     */
    public Optional<Long> newRetentionMs() {
        return Optional.ofNullable(newRetentionMs);
    }

    /**
     * @return the largest message before
     */
    public long oldMaxMessageBytes() {
        return oldMaxMessageBytes;
    }

    /**
     * @return the largest message after
     */
    public long newMaxMessageBytes() {
        return newMaxMessageBytes;
    }

    /**
     * @return the segment size before
     */
    public long oldSegmentBytes() {
        return oldSegmentBytes;
    }

    /**
     * @return the segment size after
     */
    public long newSegmentBytes() {
        return newSegmentBytes;
    }

    /**
     * @return how many segment files it deletes
     */
    public long removedFiles() {
        return removedFiles;
    }

    /**
     * @return how many bytes it deletes
     */
    public long removedBytes() {
        return removedBytes;
    }

    /**
     * @return how many messages it deletes
     */
    public long removedMessages() {
        return removedMessages;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof AlterImpactReport a
                && a.topicId == topicId
                && a.settingsVersion == settingsVersion
                && a.changed.equals(changed)
                && a.reductions.equals(reductions)
                && Objects.equals(a.oldRetentionMs, oldRetentionMs)
                && Objects.equals(a.newRetentionMs, newRetentionMs)
                && a.oldMaxMessageBytes == oldMaxMessageBytes
                && a.newMaxMessageBytes == newMaxMessageBytes
                && a.oldSegmentBytes == oldSegmentBytes
                && a.newSegmentBytes == newSegmentBytes
                && a.removedFiles == removedFiles
                && a.removedBytes == removedBytes
                && a.removedMessages == removedMessages;
    }

    @Override
    public int hashCode() {
        return Objects.hash(topicId, settingsVersion, changed, reductions, removedBytes);
    }

    @Override
    public String toString() {
        return "AlterImpactReport{topic "
                + topicId
                + " v"
                + settingsVersion
                + ", changed "
                + changed
                + ", reductions "
                + reductions
                + "}";
    }

    /** Builds {@link AlterImpactReport}. */
    public static final class Builder {

        private final long topicId;
        private final long settingsVersion;
        private List<String> changed = List.of();
        private List<String> reductions = List.of();
        private Long oldRetentionMs;
        private Long newRetentionMs;
        private long oldMaxMessageBytes;
        private long newMaxMessageBytes;
        private long oldSegmentBytes;
        private long newSegmentBytes;
        private long removedFiles;
        private long removedBytes;
        private long removedMessages;

        private Builder(long topicId, long settingsVersion) {
            this.topicId = topicId;
            this.settingsVersion = settingsVersion;
        }

        /**
         * @param value the settings it changes
         * @return this builder
         */
        public Builder changed(List<String> value) {
            this.changed = value;
            return this;
        }

        /**
         * @param value the settings whose change removes data or may refuse messages
         * @return this builder
         */
        public Builder reductions(List<String> value) {
            this.reductions = value;
            return this;
        }

        /**
         * @param before in milliseconds; null for the server's default, -1 forever
         * @param after in milliseconds; null for the server's default, -1 forever
         * @return this builder
         */
        public Builder retentionMs(Long before, Long after) {
            this.oldRetentionMs = before;
            this.newRetentionMs = after;
            return this;
        }

        /**
         * @param before the largest message before
         * @param after the largest message after
         * @return this builder
         */
        public Builder maxMessageBytes(long before, long after) {
            this.oldMaxMessageBytes = before;
            this.newMaxMessageBytes = after;
            return this;
        }

        /**
         * @param before the segment size before
         * @param after the segment size after
         * @return this builder
         */
        public Builder segmentBytes(long before, long after) {
            this.oldSegmentBytes = before;
            this.newSegmentBytes = after;
            return this;
        }

        /**
         * @param files segment files deleted
         * @param bytes bytes deleted
         * @param messages messages deleted
         * @return this builder
         */
        public Builder removed(long files, long bytes, long messages) {
            this.removedFiles = files;
            this.removedBytes = bytes;
            this.removedMessages = messages;
            return this;
        }

        /**
         * @return the impact
         */
        public AlterImpactReport build() {
            return new AlterImpactReport(this);
        }
    }
}
