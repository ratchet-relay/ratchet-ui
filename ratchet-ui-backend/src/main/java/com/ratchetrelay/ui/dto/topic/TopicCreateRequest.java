package com.ratchetrelay.ui.dto.topic;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A topic to create; an option left out takes the server's default.
 *
 * @param name its name
 * @param partitions how many partitions
 * @param maxMessageBytes the largest message
 * @param segmentBytes the segment size
 * @param retentionMs -1 for forever, else 1 or more
 * @param encryption SERVER_DEFAULT, ON or OFF
 * @param group an existing data group
 * @param createGroup a new data group (not with group)
 * @param extensions extensions to enable
 */
public record TopicCreateRequest(
    String name,
    @Nullable Integer partitions,
    @Nullable Long maxMessageBytes,
    @Nullable Long segmentBytes,
    @Nullable Long retentionMs,
    @Nullable String encryption,
    @Nullable String group,
    @Nullable String createGroup,
    @Nullable List<String> extensions) {}
