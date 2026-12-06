package com.ratchetrelay.ui.dto.certificate;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.CertificateUpload;
import com.ratchetrelay.ui.service.impl.CertificateUploadServiceImpl;
import com.ratchetrelay.ui.support.EnrollmentChecks;
import java.util.Base64;

/**
 * A certificate in a request: uploaded, {@code {"format": "pem", "certificate", "privateKey"}} or
 * {@code {"format": "pkcs12", "pkcs12": base64, "password"}}; or enrolled, {@code {"format":
 * "enrollment", "challengeId", "certificate", "signature": base64url}}. Holds secrets; never
 * logged.
 *
 * @param format {@code pem}, {@code pkcs12} or {@code enrollment}
 * @param certificate the PEM chain, leaf first
 * @param privateKey the PEM key, unencrypted PKCS#8
 * @param pkcs12 the PKCS#12 file, base64
 * @param password the PKCS#12 password
 * @param challengeId the enrollment's challenge
 * @param signature the enrollment's signature over the challenge, base64url
 */
public record CertificateRequest(
        String format,
        String certificate,
        String privateKey,
        String pkcs12,
        String password,
        String challengeId,
        String signature) {

    /**
     * @return the upload
     * @throws RefusedException INVALID for a missing or unknown format, or broken base64
     */
    public CertificateUpload toUpload() {
        if ("enrollment".equals(format)) {
            // The key never leaves the browser: a body that holds one is refused, never read.
            if (privateKey != null
                    || pkcs12 != null
                    || password != null
                    || holdsKey(certificate)
                    || holdsKey(challengeId)
                    || holdsKey(signature)) {
                throw new RefusedException(
                        RefusedException.Reason.INVALID, EnrollmentChecks.NO_KEY);
            }

            if (challengeId == null || certificate == null || signature == null) {
                throw new RefusedException(
                        RefusedException.Reason.INVALID,
                        "challengeId, certificate and signature are needed for format enrollment");
            }

            return CertificateUpload.enrollment(challengeId, certificate, signature);
        }

        if ("pem".equals(format)) {
            if (certificate == null || privateKey == null) {
                throw new RefusedException(
                        RefusedException.Reason.INVALID,
                        "certificate and privateKey are needed for format pem");
            }

            return CertificateUpload.pem(certificate, privateKey);
        }

        if ("pkcs12".equals(format)) {
            if (pkcs12 == null) {
                throw new RefusedException(
                        RefusedException.Reason.INVALID, "pkcs12 is needed for format pkcs12");
            }

            if (pkcs12.length() > CertificateUploadServiceImpl.MAX_SIZE * 2) {
                throw new RefusedException(
                        RefusedException.Reason.CERTIFICATE_INVALID,
                        "the upload is larger than 64 KiB");
            }

            byte[] bytes;

            try {
                bytes = Base64.getMimeDecoder().decode(pkcs12);
            } catch (IllegalArgumentException e) {
                throw new RefusedException(
                        RefusedException.Reason.INVALID, "pkcs12: base64 is needed");
            }

            return CertificateUpload.pkcs12(
                    bytes, password == null ? new char[0] : password.toCharArray());
        }

        throw new RefusedException(
                RefusedException.Reason.INVALID, "format: pem, pkcs12 or enrollment");
    }

    private static boolean holdsKey(String value) {
        return value != null && value.contains("PRIVATE KEY");
    }

    @Override
    public String toString() {
        return "CertificateRequest{" + format + "}";
    }
}
