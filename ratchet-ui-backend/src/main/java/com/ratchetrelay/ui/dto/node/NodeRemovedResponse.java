package com.ratchetrelay.ui.dto.node;

/**
 * After a removal.
 *
 * @param done true
 * @param seed whether the cluster entry still dials the removed node
 */
public record NodeRemovedResponse(boolean done, boolean seed) {}
