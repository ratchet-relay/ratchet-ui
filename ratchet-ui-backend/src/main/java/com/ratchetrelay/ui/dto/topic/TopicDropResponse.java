package com.ratchetrelay.ui.dto.topic;

import org.jspecify.annotations.Nullable;

/**
 * What a drop removes or removed. A drop that was not measured ({@code measured} false) counts 0
 * meaning unknown.
 *
 * @param dryRun whether nothing changed
 * @param partitions how many partitions
 * @param messageCount how many messages
 * @param bytes how many bytes
 * @param aclRules ACL rules naming the topic exactly
 * @param activeConsumers consumers attached
 * @param cursors subscription cursors
 * @param stagedTransactions open transactions holding its messages
 * @param preparedTransactions prepared transactions holding its messages
 * @param droppedGroup the data group dropped with it, null for none
 * @param droppedGroupBytes that group's transaction log bytes
 * @param measured false when the node that served the drop does not run the topic's group, so the
 *     counts are unknown; always true for a dry run
 */
public record TopicDropResponse(
    boolean dryRun,
    int partitions,
    long messageCount,
    long bytes,
    long aclRules,
    long activeConsumers,
    long cursors,
    long stagedTransactions,
    long preparedTransactions,
    @Nullable String droppedGroup,
    long droppedGroupBytes,
    boolean measured) {}
