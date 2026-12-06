package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.CertificateUpload;
import com.ratchetrelay.ui.model.certificate.UploadedCertificate;

/**
 * Reads and checks an uploaded certificate and key (u3.md section 3.1, checks 1 to 5): parse, key
 * type, key matches the leaf, the server's principal rule, dates and {@code clientAuth}. Connecting
 * is not done here. Messages never quote the key.
 */
public interface CertificateUploadService {

    /**
     * Checks an upload.
     *
     * @param upload the upload
     * @return the certificate and key
     * @throws RefusedException CERTIFICATE_INVALID, KEY_MISMATCH, NO_SPIFFE_ID, EXPIRED,
     *     NOT_YET_VALID
     */
    UploadedCertificate check(CertificateUpload upload);
}
