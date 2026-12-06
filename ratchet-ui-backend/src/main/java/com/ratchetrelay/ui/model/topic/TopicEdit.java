package com.ratchetrelay.ui.model.topic;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/**
 * A change to a topic's settings: the settings' version the user read, and each setting to change
 * (one not given stays). A retention change is a duration or forever: the protocol has no way back
 * to the server's default.
 */
public final class TopicEdit {

    private final String name;
    private final long settingsVersion;
    private final Duration retention;
    private final boolean retainForever;
    private final Long maxMessageBytes;
    private final Long segmentBytes;
    private final boolean confirmReductions;

    private TopicEdit(Builder b) {
        this.name = Objects.requireNonNull(b.name, "name");
        this.settingsVersion = b.settingsVersion;
        this.retention = b.retention;
        this.retainForever = b.retainForever;
        this.maxMessageBytes = b.maxMessageBytes;
        this.segmentBytes = b.segmentBytes;
        this.confirmReductions = b.confirmReductions;
    }

    /**
     * @param name the topic's name
     * @param settingsVersion the settings' version the user read
     * @return a builder that changes nothing yet
     */
    public static Builder builder(String name, long settingsVersion) {
        return new Builder(name, settingsVersion);
    }

    /**
     * @return the topic's name
     */
    public String name() {
        return name;
    }

    /**
     * @return the settings' version the user read
     */
    public long settingsVersion() {
        return settingsVersion;
    }

    /**
     * @return the new retention, empty when it stays or becomes forever
     */
    public Optional<Duration> retention() {
        return Optional.ofNullable(retention);
    }

    /**
     * @return whether messages are to be kept forever
     */
    public boolean retainForever() {
        return retainForever;
    }

    /**
     * @return the new largest message in bytes, empty when it stays
     */
    public Optional<Long> maxMessageBytes() {
        return Optional.ofNullable(maxMessageBytes);
    }

    /**
     * @return the new segment size in bytes, empty when it stays
     */
    public Optional<Long> segmentBytes() {
        return Optional.ofNullable(segmentBytes);
    }

    /**
     * @return whether the user confirmed a change that removes data
     */
    public boolean confirmReductions() {
        return confirmReductions;
    }

    /**
     * @return whether any setting changes
     */
    public boolean changesSomething() {
        return retention != null
                || retainForever
                || maxMessageBytes != null
                || segmentBytes != null;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof TopicEdit e
                && e.name.equals(name)
                && e.settingsVersion == settingsVersion
                && Objects.equals(e.retention, retention)
                && e.retainForever == retainForever
                && Objects.equals(e.maxMessageBytes, maxMessageBytes)
                && Objects.equals(e.segmentBytes, segmentBytes)
                && e.confirmReductions == confirmReductions;
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, settingsVersion, retention, maxMessageBytes, segmentBytes);
    }

    @Override
    public String toString() {
        return "TopicEdit{" + name + " v" + settingsVersion + "}";
    }

    /** Builds {@link TopicEdit}. */
    public static final class Builder {

        private final String name;
        private final long settingsVersion;
        private Duration retention;
        private boolean retainForever;
        private Long maxMessageBytes;
        private Long segmentBytes;
        private boolean confirmReductions;

        private Builder(String name, long settingsVersion) {
            this.name = name;
            this.settingsVersion = settingsVersion;
        }

        /**
         * @param value how long messages are to be kept
         * @return this builder
         */
        public Builder retention(Duration value) {
            this.retention = value;
            this.retainForever = false;
            return this;
        }

        /**
         * Messages are to be kept forever.
         *
         * @return this builder
         */
        public Builder retainForever() {
            this.retention = null;
            this.retainForever = true;
            return this;
        }

        /**
         * @param value the largest message in bytes, null to keep it
         * @return this builder
         */
        public Builder maxMessageBytes(Long value) {
            this.maxMessageBytes = value;
            return this;
        }

        /**
         * @param value the segment size in bytes, null to keep it
         * @return this builder
         */
        public Builder segmentBytes(Long value) {
            this.segmentBytes = value;
            return this;
        }

        /**
         * @param value whether the user confirmed a change that removes data
         * @return this builder
         */
        public Builder confirmReductions(boolean value) {
            this.confirmReductions = value;
            return this;
        }

        /**
         * @return the edit
         */
        public TopicEdit build() {
            return new TopicEdit(this);
        }
    }
}
