package com.ratchetrelay.ui.dto.topic;

import org.jspecify.annotations.Nullable;

/**
 * A settings change; a setting left out stays.
 *
 * @param settingsVersion the topic's settings version the user read
 * @param retentionMs -1 for forever, else 1 or more
 * @param maxMessageBytes the largest message
 * @param segmentBytes the segment size
 * @param confirmReductions true to go on with a change that removes data
 */
public record TopicAlterRequest(
    Long settingsVersion,
    @Nullable Long retentionMs,
    @Nullable Long maxMessageBytes,
    @Nullable Long segmentBytes,
    @Nullable Boolean confirmReductions) {}
