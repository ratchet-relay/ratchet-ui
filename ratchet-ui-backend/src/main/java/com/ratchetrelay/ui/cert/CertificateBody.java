package com.ratchetrelay.ui.cert;

import com.ratchetrelay.ui.api.RefusedException;
import java.util.Base64;

/**
 * An uploaded certificate in a request: {@code {"format": "pem", "certificate", "privateKey"}} or
 * {@code {"format": "pkcs12", "pkcs12": base64, "password"}}. Holds secrets; never logged.
 *
 * @param format {@code pem} or {@code pkcs12}
 * @param certificate the PEM chain, leaf first
 * @param privateKey the PEM key, unencrypted PKCS#8
 * @param pkcs12 the PKCS#12 file, base64
 * @param password the PKCS#12 password
 */
public record CertificateBody(
        String format, String certificate, String privateKey, String pkcs12, String password) {

    /**
     * @return the upload
     * @throws RefusedException INVALID for a missing or unknown format, or broken base64
     */
    public CertificateUpload toUpload() {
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

            if (pkcs12.length() > DefaultCertificateUploads.MAX_SIZE * 2) {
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

        throw new RefusedException(RefusedException.Reason.INVALID, "format: pem or pkcs12");
    }

    @Override
    public String toString() {
        return "CertificateBody{" + format + "}";
    }
}
