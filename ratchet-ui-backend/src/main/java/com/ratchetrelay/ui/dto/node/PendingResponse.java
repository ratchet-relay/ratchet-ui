package com.ratchetrelay.ui.dto.node;

/**
 * A change whose wait ran out.
 *
 * @param done false
 */
public record PendingResponse(boolean done) {}
