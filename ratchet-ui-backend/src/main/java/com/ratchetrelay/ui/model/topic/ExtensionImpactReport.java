package com.ratchetrelay.ui.model.topic;

import java.util.Objects;

/** What an extension change does to a topic, or did: the answer of a dry run and of the change. */
public final class ExtensionImpactReport {

    private final long topicId;
    private final long extensionVersion;
    private final long added;
    private final long removed;
    private final long enabledCount;

    /**
     * @param topicId the topic's id
     * @param extensionVersion the extensions' version after the change
     * @param added how many extensions it enables
     * @param removed how many it disables
     * @param enabledCount how many are enabled after it
     */
    public ExtensionImpactReport(
            long topicId, long extensionVersion, long added, long removed, long enabledCount) {
        this.topicId = topicId;
        this.extensionVersion = extensionVersion;
        this.added = added;
        this.removed = removed;
        this.enabledCount = enabledCount;
    }

    /**
     * @return the topic's id
     */
    public long topicId() {
        return topicId;
    }

    /**
     * @return the extensions' version after the change
     */
    public long extensionVersion() {
        return extensionVersion;
    }

    /**
     * @return how many extensions it enables
     */
    public long added() {
        return added;
    }

    /**
     * @return how many it disables
     */
    public long removed() {
        return removed;
    }

    /**
     * @return how many are enabled after it
     */
    public long enabledCount() {
        return enabledCount;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ExtensionImpactReport e
                && e.topicId == topicId
                && e.extensionVersion == extensionVersion
                && e.added == added
                && e.removed == removed
                && e.enabledCount == enabledCount;
    }

    @Override
    public int hashCode() {
        return Objects.hash(topicId, extensionVersion, added, removed, enabledCount);
    }

    @Override
    public String toString() {
        return "ExtensionImpactReport{topic "
                + topicId
                + " v"
                + extensionVersion
                + " +"
                + added
                + " -"
                + removed
                + "}";
    }
}
