package com.ratchetrelay.ui.dto.issuer;

/**
 * {@code PUT /api/clusters/{id}/issuer}: the operator's signed chain.
 *
 * @param chain PEM: the intermediate, then the client CA (and any CA above it), as {@code
 *     rr_certgen intermediate} writes {@code NAME-chain.pem}
 */
public record IssuerChainRequest(String chain) {

    @Override
    public String toString() {
        return "IssuerChainRequest{}";
    }
}
