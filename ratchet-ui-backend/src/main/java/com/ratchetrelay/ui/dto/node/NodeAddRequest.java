package com.ratchetrelay.ui.dto.node;

/**
 * A node to add.
 *
 * @param address host:port, as in its certificate
 * @param readOnly true for a member that never votes
 * @param waitFor MEMBER (the default) or VOTER
 */
public record NodeAddRequest(String address, Boolean readOnly, String waitFor) {}
