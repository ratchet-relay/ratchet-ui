package com.ratchetrelay.ui.dto.topic;

import org.jspecify.annotations.Nullable;

/**
 * What a drop removes or removed.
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
    long droppedGroupBytes) {}
