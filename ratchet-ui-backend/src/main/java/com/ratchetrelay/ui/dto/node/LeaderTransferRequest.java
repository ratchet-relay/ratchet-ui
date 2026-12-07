package com.ratchetrelay.ui.dto.node;

import org.jspecify.annotations.Nullable;

/**
 * A leader transfer.
 *
 * @param to the node to lead the group; null to let the leader pick
 */
public record LeaderTransferRequest(@Nullable Integer to) {}
