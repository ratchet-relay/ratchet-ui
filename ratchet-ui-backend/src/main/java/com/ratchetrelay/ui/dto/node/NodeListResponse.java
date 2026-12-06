package com.ratchetrelay.ui.dto.node;

import java.util.List;

/**
 * The node list.
 *
 * @param nodes the nodes, in the server's order
 */
public record NodeListResponse(List<NodeResponse> nodes) {}
