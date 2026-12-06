package com.ratchetrelay.ui.dto.node;

/**
 * After a leader transfer.
 *
 * @param leader the new leader's node id
 */
public record LeaderResponse(int leader) {}
