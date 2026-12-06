package com.ratchetrelay.ui.dto.issuer;

import java.time.Instant;

/**
 * The CA an issuer chains to: the last certificate of its chain.
 *
 * @param subject its subject
 * @param fingerprintSha256 its SHA-256, hex
 * @param notAfter the end of its validity
 */
public record IssuerAnchorResponse(String subject, String fingerprintSha256, Instant notAfter) {}
