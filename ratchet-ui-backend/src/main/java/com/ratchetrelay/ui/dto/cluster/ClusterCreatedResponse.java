package com.ratchetrelay.ui.dto.cluster;

import com.ratchetrelay.ui.dto.certificate.CertificateResponse;

/**
 * A cluster just added.
 *
 * @param cluster the cluster
 * @param certificate the adder's certificate
 * @param me the adder's rights there
 */
public record ClusterCreatedResponse(
        ClusterResponse cluster, CertificateResponse certificate, MeResponse me) {}
