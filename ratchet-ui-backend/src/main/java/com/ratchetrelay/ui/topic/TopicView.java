package com.ratchetrelay.ui.topic;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * One topic as the server describes it: settings, size, versions and extensions. Retention: a
 * duration, forever, or the server's default.
 */
public final class TopicView {

    private final String name;
    private final long id;
    private final String group;
    private final int partitions;
    private final long maxMessageBytes;
    private final long segmentBytes;
    private final Duration retention;
    private final boolean retainForever;
    private final long messageCount;
    private final boolean encrypted;
    private final long settingsVersion;
    private final long extensionVersion;
    private final List<String> extensions;

    private TopicView(Builder b) {
        this.name = Objects.requireNonNull(b.name, "name");
        this.id = b.id;
        this.group = Objects.requireNonNull(b.group, "group");
        this.partitions = b.partitions;
        this.maxMessageBytes = b.maxMessageBytes;
        this.segmentBytes = b.segmentBytes;
        this.retention = b.retention;
        this.retainForever = b.retainForever;
        this.messageCount = b.messageCount;
        this.encrypted = b.encrypted;
        this.settingsVersion = b.settingsVersion;
        this.extensionVersion = b.extensionVersion;
        this.extensions = List.copyOf(b.extensions);
    }

    /**
     * @param name the topic's name
     * @param id its id
     * @param group its data group
     * @return a builder (retention: the server's default)
     */
    public static Builder builder(String name, long id, String group) {
        return new Builder(name, id, group);
    }

    /**
     * @return the name
     */
    public String name() {
        return name;
    }

    /**
     * @return the id
     */
    public long id() {
        return id;
    }

    /**
     * @return its data group
     */
    public String group() {
        return group;
    }

    /**
     * @return how many partitions
     */
    public int partitions() {
        return partitions;
    }

    /**
     * @return the largest message, in bytes
     */
    public long maxMessageBytes() {
        return maxMessageBytes;
    }

    /**
     * @return the segment size, in bytes
     */
    public long segmentBytes() {
        return segmentBytes;
    }

    /**
     * @return the retention, empty for forever or the server's default
     */
    public Optional<Duration> retention() {
        return Optional.ofNullable(retention);
    }

    /**
     * @return whether messages are kept forever
     */
    public boolean retainForever() {
        return retainForever;
    }

    /**
     * @return how many messages it holds
     */
    public long messageCount() {
        return messageCount;
    }

    /**
     * @return whether it is encrypted at rest
     */
    public boolean encrypted() {
        return encrypted;
    }

    /**
     * @return the settings' version (for an alter)
     */
    public long settingsVersion() {
        return settingsVersion;
    }

    /**
     * @return the extensions' version (for an extension change)
     */
    public long extensionVersion() {
        return extensionVersion;
    }

    /**
     * @return the extensions enabled on it
     */
    public List<String> extensions() {
        return extensions;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof TopicView t
                && t.name.equals(name)
                && t.id == id
                && t.group.equals(group)
                && t.partitions == partitions
                && t.maxMessageBytes == maxMessageBytes
                && t.segmentBytes == segmentBytes
                && Objects.equals(t.retention, retention)
                && t.retainForever == retainForever
                && t.messageCount == messageCount
                && t.encrypted == encrypted
                && t.settingsVersion == settingsVersion
                && t.extensionVersion == extensionVersion
                && t.extensions.equals(extensions);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, id, settingsVersion, extensionVersion, messageCount);
    }

    @Override
    public String toString() {
        return "TopicView{" + name + " #" + id + " in " + group + ", v" + settingsVersion + "}";
    }

    /** Builds {@link TopicView}. */
    public static final class Builder {

        private final String name;
        private final long id;
        private final String group;
        private int partitions = 1;
        private long maxMessageBytes;
        private long segmentBytes;
        private Duration retention;
        private boolean retainForever;
        private long messageCount;
        private boolean encrypted;
        private long settingsVersion;
        private long extensionVersion;
        private List<String> extensions = List.of();

        private Builder(String name, long id, String group) {
            this.name = name;
            this.id = id;
            this.group = group;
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
         * @param value the largest message, in bytes
         * @return this builder
         */
        public Builder maxMessageBytes(long value) {
            this.maxMessageBytes = value;
            return this;
        }

        /**
         * @param value the segment size, in bytes
         * @return this builder
         */
        public Builder segmentBytes(long value) {
            this.segmentBytes = value;
            return this;
        }

        /**
         * @param value how long messages are kept
         * @return this builder
         */
        public Builder retention(Duration value) {
            this.retention = value;
            this.retainForever = false;
            return this;
        }

        /**
         * Messages are kept forever.
         *
         * @return this builder
         */
        public Builder retainForever() {
            this.retention = null;
            this.retainForever = true;
            return this;
        }

        /**
         * The server's default retention.
         *
         * @return this builder
         */
        public Builder retentionServerDefault() {
            this.retention = null;
            this.retainForever = false;
            return this;
        }

        /**
         * @param value how many messages it holds
         * @return this builder
         */
        public Builder messageCount(long value) {
            this.messageCount = value;
            return this;
        }

        /**
         * @param value whether it is encrypted at rest
         * @return this builder
         */
        public Builder encrypted(boolean value) {
            this.encrypted = value;
            return this;
        }

        /**
         * @param value the settings' version
         * @return this builder
         */
        public Builder settingsVersion(long value) {
            this.settingsVersion = value;
            return this;
        }

        /**
         * @param value the extensions' version
         * @return this builder
         */
        public Builder extensionVersion(long value) {
            this.extensionVersion = value;
            return this;
        }

        /**
         * @param value the extensions enabled
         * @return this builder
         */
        public Builder extensions(List<String> value) {
            this.extensions = value;
            return this;
        }

        /**
         * @return the topic
         */
        public TopicView build() {
            return new TopicView(this);
        }
    }
}
