package com.ratchetrelay.ui.model.topic;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A topic to create: its name and the options given. An option not given takes the server's
 * default. Retention: a duration, forever, or (neither) the server's default.
 */
public final class TopicSpec {

    /** Encryption at rest. */
    public enum Encryption {
        /** As the server is set. */
        SERVER_DEFAULT,
        /** Encrypted. */
        ON,
        /** Not encrypted. */
        OFF
    }

    private final String name;
    private final Integer partitions;
    private final Long maxMessageBytes;
    private final Long segmentBytes;
    private final Duration retention;
    private final boolean retainForever;
    private final Encryption encryption;
    private final String group;
    private final String createGroup;
    private final List<String> extensions;

    private TopicSpec(Builder b) {
        this.name = Objects.requireNonNull(b.name, "name");
        this.partitions = b.partitions;
        this.maxMessageBytes = b.maxMessageBytes;
        this.segmentBytes = b.segmentBytes;
        this.retention = b.retention;
        this.retainForever = b.retainForever;
        this.encryption = Objects.requireNonNull(b.encryption, "encryption");
        this.group = b.group;
        this.createGroup = b.createGroup;
        this.extensions = List.copyOf(b.extensions);
    }

    /**
     * @param name the topic's name
     * @return a builder: every option the server's default
     */
    public static Builder builder(String name) {
        return new Builder(name);
    }

    /**
     * @return the topic's name
     */
    public String name() {
        return name;
    }

    /**
     * @return how many partitions, empty for the server's default
     */
    public Optional<Integer> partitions() {
        return Optional.ofNullable(partitions);
    }

    /**
     * @return the largest message in bytes, empty for the server's default
     */
    public Optional<Long> maxMessageBytes() {
        return Optional.ofNullable(maxMessageBytes);
    }

    /**
     * @return the segment size in bytes, empty for the server's default
     */
    public Optional<Long> segmentBytes() {
        return Optional.ofNullable(segmentBytes);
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
     * @return encryption at rest
     */
    public Encryption encryption() {
        return encryption;
    }

    /**
     * @return the existing data group to put it in, empty for the default group
     */
    public Optional<String> group() {
        return Optional.ofNullable(group);
    }

    /**
     * @return a new data group to create for it, empty for none
     */
    public Optional<String> createGroup() {
        return Optional.ofNullable(createGroup);
    }

    /**
     * @return the extensions to enable on it
     */
    public List<String> extensions() {
        return extensions;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof TopicSpec t
                && t.name.equals(name)
                && Objects.equals(t.partitions, partitions)
                && Objects.equals(t.maxMessageBytes, maxMessageBytes)
                && Objects.equals(t.segmentBytes, segmentBytes)
                && Objects.equals(t.retention, retention)
                && t.retainForever == retainForever
                && t.encryption == encryption
                && Objects.equals(t.group, group)
                && Objects.equals(t.createGroup, createGroup)
                && t.extensions.equals(extensions);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, partitions, retention, group, createGroup, extensions);
    }

    @Override
    public String toString() {
        return "TopicSpec{" + name + "}";
    }

    /** Builds {@link TopicSpec}. */
    public static final class Builder {

        private final String name;
        private Integer partitions;
        private Long maxMessageBytes;
        private Long segmentBytes;
        private Duration retention;
        private boolean retainForever;
        private Encryption encryption = Encryption.SERVER_DEFAULT;
        private String group;
        private String createGroup;
        private List<String> extensions = List.of();

        private Builder(String name) {
            this.name = name;
        }

        /**
         * @param value how many partitions, null for the server's default
         * @return this builder
         */
        public Builder partitions(Integer value) {
            this.partitions = value;
            return this;
        }

        /**
         * @param value the largest message in bytes, null for the server's default
         * @return this builder
         */
        public Builder maxMessageBytes(Long value) {
            this.maxMessageBytes = value;
            return this;
        }

        /**
         * @param value the segment size in bytes, null for the server's default
         * @return this builder
         */
        public Builder segmentBytes(Long value) {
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
         * @param value encryption at rest
         * @return this builder
         */
        public Builder encryption(Encryption value) {
            this.encryption = value;
            return this;
        }

        /**
         * @param value an existing data group, null for the default group
         * @return this builder
         */
        public Builder group(String value) {
            this.group = value;
            return this;
        }

        /**
         * @param value a new data group to create, null for none
         * @return this builder
         */
        public Builder createGroup(String value) {
            this.createGroup = value;
            return this;
        }

        /**
         * @param value the extensions to enable
         * @return this builder
         */
        public Builder extensions(List<String> value) {
            this.extensions = value;
            return this;
        }

        /**
         * @return the spec
         */
        public TopicSpec build() {
            return new TopicSpec(this);
        }
    }
}
