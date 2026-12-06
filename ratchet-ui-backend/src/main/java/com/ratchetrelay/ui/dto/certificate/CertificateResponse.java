package com.ratchetrelay.ui.dto.certificate;

import com.ratchetrelay.ui.model.certificate.CertificateInfo;
import com.ratchetrelay.ui.model.certificate.UserCertificate;
import java.time.Instant;

/**
 * A user's certificate for a cluster, as the REST API shows it. Never the key.
 *
 * @param spiffeId the principal
 * @param subject the leaf's subject
 * @param issuer the leaf's issuer
 * @param serialNumber the leaf's serial number, hex
 * @param notBefore start of validity
 * @param notAfter end of validity
 * @param fingerprintSha256 SHA-256 of the leaf, hex
 * @param chainLength certificates in the chain
 * @param keyAlgorithm the key type
 * @param uploadedAt when it was uploaded
 * @param adminAll whether the last proof found admin on {@code *}
 * @param rightsCheckedAt when the rights were last read
 * @param enrolled whether it is an enrollment (mode {@code issued}: no key is stored)
 */
public record CertificateResponse(
        String spiffeId,
        String subject,
        String issuer,
        String serialNumber,
        Instant notBefore,
        Instant notAfter,
        String fingerprintSha256,
        int chainLength,
        String keyAlgorithm,
        Instant uploadedAt,
        boolean adminAll,
        Instant rightsCheckedAt,
        boolean enrolled) {

    /**
     * @param c the stored certificate
     * @return its view
     */
    public static CertificateResponse of(UserCertificate c) {
        CertificateInfo i = c.info();
        return new CertificateResponse(
                i.spiffeId(),
                i.subject(),
                i.issuer(),
                i.serialNumber(),
                i.notBefore(),
                i.notAfter(),
                i.fingerprintSha256(),
                i.chainLength(),
                i.keyAlgorithm(),
                c.createdAt(),
                c.adminAll(),
                c.rightsCheckedAt().orElse(null),
                c.privateKey().isEmpty());
    }
}
