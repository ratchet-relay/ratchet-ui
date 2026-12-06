package com.ratchetrelay.ui.dto.pending;

import java.time.Instant;

/**
 * A pending cluster of the user's, waiting on the operator's signed chain.
 *
 * @param clusterId the cluster
 * @param cluster its name
 * @param waitingSince since when its key and CSR wait
 */
public record PendingClusterResponse(long clusterId, String cluster, Instant waitingSince) {}
