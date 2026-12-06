package com.ratchetrelay.ui.dto.node;

/**
 * A leader transfer.
 *
 * @param to the node to lead the group; null to let the leader pick
 */
public record LeaderTransferRequest(Integer to) {}
