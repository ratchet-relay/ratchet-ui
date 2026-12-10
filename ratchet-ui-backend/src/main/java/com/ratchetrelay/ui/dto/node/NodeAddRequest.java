package com.ratchetrelay.ui.dto.node;

import org.jspecify.annotations.Nullable;

/**
 * A node to add.
 *
 * @param address host:port, as in its certificate
 * @param readOnly true for a member that never votes
 * @param waitFor member (the default) or voter
 */
public record NodeAddRequest(
    String address, @Nullable Boolean readOnly, @Nullable String waitFor) {}
