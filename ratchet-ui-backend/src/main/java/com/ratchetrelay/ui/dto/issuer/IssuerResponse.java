package com.ratchetrelay.ui.dto.issuer;

import com.ratchetrelay.ui.model.issuer.IssuerStatus;
import java.util.List;

/**
 * {@code GET /api/clusters/{id}/issuer}: a cluster's issuers.
 *
 * @param clusterId the cluster
 * @param active the active issuer, null for none
 * @param waiting the key and CSR waiting for a signed chain, null for none
 * @param warnings what the active issuer warns about (no name constraint, an end near or past)
 */
public record IssuerResponse(
        long clusterId,
        ActiveIssuerResponse active,
        WaitingIssuerResponse waiting,
        List<String> warnings) {

    /**
     * @param s the issuers
     * @return the response
     */
    public static IssuerResponse of(IssuerStatus s) {
        return new IssuerResponse(
                s.cluster().id(),
                s.active().map(ActiveIssuerResponse::of).orElse(null),
                s.waiting().map(w -> WaitingIssuerResponse.of(s.cluster(), w)).orElse(null),
                s.warnings());
    }
}
