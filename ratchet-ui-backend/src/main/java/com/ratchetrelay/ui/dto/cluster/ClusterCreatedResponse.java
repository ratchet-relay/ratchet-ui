package com.ratchetrelay.ui.dto.cluster;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.ratchetrelay.ui.dto.certificate.CertificateResponse;
import com.ratchetrelay.ui.dto.issuer.IssuerResponse;
import org.jspecify.annotations.Nullable;

/**
 * A cluster just added: in mode {@code uploaded} with the adder's certificate and rights; in mode
 * {@code issued} pending, with its issuer (the waiting key's CSR and the operator's command).
 *
 * @param cluster the cluster
 * @param certificate the adder's certificate; left out for mode {@code issued}
 * @param me the adder's rights there; left out for mode {@code issued}
 * @param issuer the issuer; left out for mode {@code uploaded}
 */
public record ClusterCreatedResponse(
    ClusterResponse cluster,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable CertificateResponse certificate,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable MeResponse me,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable IssuerResponse issuer) {}
