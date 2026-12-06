package com.ratchetrelay.ui.dto.setup;

/**
 * Step 10 state.
 *
 * @param state {@code todo} or {@code done}
 * @param requires what the cluster must hold for the first user's certificate
 */
public record FirstClusterResponse(String state, String requires) {}
