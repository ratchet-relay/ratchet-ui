package com.ratchetrelay.ui.dto.setup;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.ratchetrelay.ui.dto.cluster.ClusterResponse;
import com.ratchetrelay.ui.dto.issuer.IssuerResponse;

/**
 * Step 10 state.
 *
 * @param state {@code todo}; in mode {@code issued} {@code issuer} (the CSR waits for the
 *     operator's signed chain) or {@code enroll} (the chain is taken: the first user enrolls); then
 *     {@code done}
 * @param requires what the cluster must hold for the first user's certificate, and the operator's
 *     command for mode {@code issued}
 * @param cluster the pending cluster (mode {@code issued}), to its creator only
 * @param issuer its issuer (the CSR and the command while it waits), to its creator only
 */
public record FirstClusterResponse(
        String state,
        String requires,
        @JsonInclude(JsonInclude.Include.NON_NULL) ClusterResponse cluster,
        @JsonInclude(JsonInclude.Include.NON_NULL) IssuerResponse issuer) {}
