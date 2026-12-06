package com.ratchetrelay.ui.dto.cluster;

import com.ratchetrelay.ui.dto.certificate.CertificateStateResponse;

/**
 * A cluster in the list.
 *
 * @param id the id
 * @param name the name
 * @param mode {@code uploaded} or {@code issued}
 * @param certificate the caller's certificate there, null for none
 */
public record ClusterListItemResponse(
        long id, String name, String mode, CertificateStateResponse certificate) {}
