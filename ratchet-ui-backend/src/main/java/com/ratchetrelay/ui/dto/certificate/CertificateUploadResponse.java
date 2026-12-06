package com.ratchetrelay.ui.dto.certificate;

import com.ratchetrelay.ui.dto.cluster.MeResponse;

/**
 * An upload's answer.
 *
 * @param certificate the certificate as stored
 * @param me the rights read with it
 */
public record CertificateUploadResponse(CertificateResponse certificate, MeResponse me) {}
