package com.ratchetrelay.ui.dto.certificate;

import java.time.Instant;

/**
 * The caller's certificate, in the list.
 *
 * @param spiffeId the principal
 * @param notAfter end of validity
 * @param expired whether it has expired
 */
public record CertificateStateResponse(String spiffeId, Instant notAfter, boolean expired) {}
