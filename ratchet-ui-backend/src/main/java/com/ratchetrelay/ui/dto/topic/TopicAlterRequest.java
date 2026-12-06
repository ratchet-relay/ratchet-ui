package com.ratchetrelay.ui.dto.topic;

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
        Long retentionMs,
        Long maxMessageBytes,
        Long segmentBytes,
        Boolean confirmReductions) {}
