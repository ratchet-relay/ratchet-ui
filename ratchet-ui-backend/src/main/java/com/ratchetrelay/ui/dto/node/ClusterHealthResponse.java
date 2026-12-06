package com.ratchetrelay.ui.dto.node;

import java.util.List;

/**
 * The cluster's health.
 *
 * @param worst the worst node state
 * @param nodes the nodes
 */
public record ClusterHealthResponse(String worst, List<NodeResponse> nodes) {}
