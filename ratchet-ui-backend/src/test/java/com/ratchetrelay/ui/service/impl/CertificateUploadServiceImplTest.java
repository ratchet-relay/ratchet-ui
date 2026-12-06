package com.ratchetrelay.ui.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.TestCertificates;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.CertificateUpload;
import com.ratchetrelay.ui.model.certificate.UploadedCertificate;
import com.ratchetrelay.ui.service.CertificateUploadService;
import java.security.SecureRandom;
import java.time.Clock;
import org.junit.jupiter.api.Test;

/** The checks of an uploaded certificate and key (u3.md section 3.1, checks 1 to 5). */
public class CertificateUploadServiceImplTest {

    private static final String ANN = "spiffe://example.org/user/ann";
    private final CertificateUploadService uploads =
            new CertificateUploadServiceImpl(Clock.systemUTC(), new SecureRandom());

    @Test
    void pemChainEcP256() {
        TestCertificates.Made m = TestCertificates.ec(ANN).eku("clientAuth").signedByCa().make();
        UploadedCertificate c =
                uploads.check(CertificateUpload.pem(m.certificatePem(), m.keyPem()));
        assertEquals(ANN, c.spiffeId());
        assertEquals("EC P-256", c.info().keyAlgorithm());
        assertEquals(2, c.info().chainLength());
        assertEquals("CN=Test Clients CA", c.info().issuer());
        assertEquals(64, c.info().fingerprintSha256().length());
        assertFalse(c.toString().contains("PRIVATE"));
    }

    @Test
    void keyTypes() {
        assertEquals(
                "EC P-384",
                check(TestCertificates.ec(ANN).key("EC", "secp384r1", 0)).info().keyAlgorithm());
        assertEquals(
                "RSA 2048",
                check(TestCertificates.ec(ANN).key("RSA", null, 2048)).info().keyAlgorithm());
        assertEquals(
                "Ed25519",
                check(TestCertificates.ec(ANN).key("Ed25519", null, 0)).info().keyAlgorithm());
        refused(
                RefusedException.Reason.CERTIFICATE_INVALID,
                "1024 bits",
                pem(TestCertificates.ec(ANN).key("RSA", null, 1024).make()));
        refused(
                RefusedException.Reason.CERTIFICATE_INVALID,
                "curve",
                pem(TestCertificates.ec(ANN).key("EC", "secp521r1", 0).make()));
    }

    @Test
    void pkcs12RightAndWrongPassword() {
        TestCertificates.Made m = TestCertificates.ec(ANN).signedByCa().make();
        UploadedCertificate c =
                uploads.check(
                        CertificateUpload.pkcs12(
                                m.pkcs12(), TestCertificates.PASSWORD.toCharArray()));
        assertEquals(ANN, c.spiffeId());
        assertEquals(2, c.info().chainLength());
        refused(
                RefusedException.Reason.CERTIFICATE_INVALID,
                "password is wrong",
                CertificateUpload.pkcs12(m.pkcs12(), "wrong".toCharArray()));
    }

    @Test
    void keysOfOtherFormsRefusedWithTheHint() {
        TestCertificates.Made m = TestCertificates.ec(ANN).make();
        String cert = m.certificatePem();
        refused(
                RefusedException.Reason.CERTIFICATE_INVALID,
                "openssl pkcs8 -topk8 -nocrypt",
                CertificateUpload.pem(
                        cert,
                        "-----BEGIN ENCRYPTED PRIVATE KEY-----\nAAAA\n-----END ENCRYPTED PRIVATE KEY-----\n"));
        refused(
                RefusedException.Reason.CERTIFICATE_INVALID,
                "openssl pkcs8 -topk8 -nocrypt",
                CertificateUpload.pem(
                        cert,
                        "-----BEGIN EC PRIVATE KEY-----\nAAAA\n-----END EC PRIVATE KEY-----\n"));
        refused(
                RefusedException.Reason.CERTIFICATE_INVALID,
                "openssl pkcs8 -topk8 -nocrypt",
                CertificateUpload.pem(
                        cert,
                        "-----BEGIN RSA PRIVATE KEY-----\nProc-Type: 4,ENCRYPTED\nAAAA\n"
                                + "-----END RSA PRIVATE KEY-----\n"));
        refused(
                RefusedException.Reason.CERTIFICATE_INVALID,
                "exactly one",
                CertificateUpload.pem(cert, ""));
        refused(
                RefusedException.Reason.CERTIFICATE_INVALID,
                "no PEM certificate",
                CertificateUpload.pem("", m.keyPem()));
    }

    @Test
    void mismatchNoSpiffeIdDatesAndUsage() {
        TestCertificates.Made a = TestCertificates.ec(ANN).make();
        TestCertificates.Made b = TestCertificates.ec(ANN).make();
        RefusedException e =
                refused(
                        RefusedException.Reason.KEY_MISMATCH,
                        "does not belong",
                        CertificateUpload.pem(a.certificatePem(), b.keyPem()));
        assertFalse(e.getMessage().contains("PRIVATE KEY"), "never quotes the key");
        refused(
                RefusedException.Reason.NO_SPIFFE_ID,
                "SPIFFE",
                pem(TestCertificates.ec(null).san("dns:ann.example.org").make()));
        refused(
                RefusedException.Reason.NO_SPIFFE_ID,
                "SPIFFE",
                pem(TestCertificates.ec("spiffe://example.org/node/n1").make()));
        refused(
                RefusedException.Reason.EXPIRED,
                "expired",
                pem(TestCertificates.ec(ANN).dates("-10d", 2).make()));
        refused(
                RefusedException.Reason.NOT_YET_VALID,
                "valid from",
                pem(TestCertificates.ec(ANN).dates("+2d", 10).make()));
        refused(
                RefusedException.Reason.CERTIFICATE_INVALID,
                "clientAuth",
                pem(TestCertificates.ec(ANN).eku("serverAuth").make()));
        assertEquals(ANN, check(TestCertificates.ec(ANN).eku("serverAuth,clientAuth")).spiffeId());
    }

    @Test
    void sizeLimit() {
        TestCertificates.Made m = TestCertificates.ec(ANN).make();
        String padded = m.certificatePem() + " ".repeat(CertificateUploadServiceImpl.MAX_SIZE);
        refused(
                RefusedException.Reason.CERTIFICATE_INVALID,
                "64 KiB",
                CertificateUpload.pem(padded, m.keyPem()));
    }

    @Test
    void pkcs12IsWiped() {
        byte[] bytes = TestCertificates.ec(ANN).make().pkcs12();
        char[] password = TestCertificates.PASSWORD.toCharArray();
        CertificateUpload u = CertificateUpload.pkcs12(bytes, password);
        u.wipe();

        for (byte b : bytes) {
            assertEquals(0, b);
        }

        assertTrue(
                new String(password).isBlank()
                        || new String(password).chars().allMatch(c -> c == 0));
    }

    private UploadedCertificate check(TestCertificates spec) {
        return uploads.check(pem(spec.make()));
    }

    private static CertificateUpload pem(TestCertificates.Made m) {
        return CertificateUpload.pem(m.certificatePem(), m.keyPem());
    }

    private RefusedException refused(
            RefusedException.Reason reason, String text, CertificateUpload upload) {
        RefusedException e = assertThrows(RefusedException.class, () -> uploads.check(upload));
        assertEquals(reason, e.reason(), e.getMessage());
        assertTrue(e.getMessage().contains(text), e.getMessage());
        return e;
    }
}
