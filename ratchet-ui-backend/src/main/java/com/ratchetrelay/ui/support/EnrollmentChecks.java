package com.ratchetrelay.ui.support;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.certificate.CertificateInfo;
import com.ratchetrelay.ui.service.impl.CertificateUploadServiceImpl;
import java.security.GeneralSecurityException;
import java.security.InvalidAlgorithmParameterException;
import java.security.cert.CertPathBuilder;
import java.security.cert.CertPathBuilderException;
import java.security.cert.CertStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateParsingException;
import java.security.cert.CollectionCertStoreParameters;
import java.security.cert.PKIXBuilderParameters;
import java.security.cert.PKIXCertPathBuilderResult;
import java.security.cert.TrustAnchor;
import java.security.cert.X509CertSelector;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;

/**
 * The stateless checks of an enrollment (u5.md section 3.1 item 4), as {@link IssuerChains} has the
 * issuer's: the chain and its key type, its trust (PKIX to the cluster's anchor, never through this
 * UI's own intermediate, for clients), the principal (the server's rule, in the cluster's trust
 * domain and the intermediate's name constraint), and the dates. The caller runs them in that
 * order, the signature over the challenge between the first two. Messages never quote a
 * certificate.
 */
public final class EnrollmentChecks {

    /**
     * The most certificates in an enrolled chain: the leaf and the CAs up to the server's depth.
     */
    public static final int MAX_CERTIFICATES = 4;

    /** The clock skew allowed at the start of validity, as for an upload. */
    public static final Duration SKEW = Duration.ofMinutes(5);

    /** The refusal of a body holding a private key. */
    public static final String NO_KEY =
            "the key never leaves your browser: send the certificate and the signature only";

    private static final String CERTIFICATE = "CERTIFICATE";
    private static final String CLIENT_AUTH = "1.3.6.1.5.5.7.3.2";

    private EnrollmentChecks() {}

    /**
     * The enrolled chain, leaf first: one to four {@code CERTIFICATE} blocks, the leaf's key of a
     * type the UI takes (as an upload: EC P-256 or P-384, RSA of 2048 bits or more, Ed25519).
     *
     * @param pem the PEM text
     * @return the chain
     * @throws RefusedException INVALID for a private key in it, CERTIFICATE_INVALID
     */
    public static List<X509Certificate> parse(String pem) {
        if (pem == null || pem.isBlank()) {
            throw invalid("certificate: the PEM chain is needed, the leaf first");
        }

        if (pem.contains("PRIVATE KEY")) {
            throw new RefusedException(RefusedException.Reason.INVALID, NO_KEY);
        }

        List<X509Certificate> chain = new ArrayList<>();

        for (Pem.Block b : Pem.blocks(pem, "certificate")) {
            if (!b.label().equals(CERTIFICATE)) {
                throw invalid(
                        "certificate: only CERTIFICATE blocks are expected, not "
                                + b.label()
                                + " blocks");
            }

            chain.add(Pem.certificate(b.der(), "certificate"));
        }

        if (chain.isEmpty()) {
            throw invalid("certificate: no PEM certificate (-----BEGIN CERTIFICATE-----) found");
        }

        if (chain.size() > MAX_CERTIFICATES) {
            throw invalid("certificate: at most " + MAX_CERTIFICATES + " certificates");
        }

        CertificateUploadServiceImpl.keyAlgorithm(chain.get(0).getPublicKey());
        return chain;
    }

    /**
     * Checks that the leaf chains to the cluster's anchor (PKIX, with the given CAs and those the
     * issuer's chain holds above its intermediate), never through this UI's own intermediate (a
     * session certificate cannot enroll), and is for clients ({@code clientAuth} when it has an
     * extended key usage). Checked at now, or within the leaf's validity when now is outside it:
     * the dates are checked after, with their own reasons.
     *
     * @param chain the enrolled chain, leaf first
     * @param intermediate the cluster's active intermediate (this UI's)
     * @param above the CAs above it, the anchor last
     * @param now now
     * @throws RefusedException UNTRUSTED_CERTIFICATE
     */
    public static void trust(
            List<X509Certificate> chain,
            X509Certificate intermediate,
            List<X509Certificate> above,
            Instant now) {
        X509Certificate leaf = chain.get(0);
        X509Certificate anchor = above.get(above.size() - 1);

        for (X509Certificate c : chain) {
            if (c.getPublicKey().equals(intermediate.getPublicKey()) || signedBy(c, intermediate)) {
                throw untrusted(
                        "this certificate comes from this UI's own issuer: enroll the certificate"
                                + " the cluster's client CA issued to you");
            }
        }

        List<Certificate> pool = new ArrayList<>(chain);

        for (X509Certificate c : above.subList(0, above.size() - 1)) {
            pool.add(c);
        }

        pool.removeIf(anchor::equals);
        X509CertSelector target = new X509CertSelector();
        target.setCertificate(leaf);
        PKIXCertPathBuilderResult built;

        try {
            PKIXBuilderParameters parameters =
                    new PKIXBuilderParameters(Set.of(new TrustAnchor(anchor, null)), target);
            parameters.setRevocationEnabled(false);
            parameters.setDate(Date.from(within(leaf, now)));
            parameters.setMaxPathLength(MAX_CERTIFICATES - 2);
            parameters.addCertStore(
                    CertStore.getInstance("Collection", new CollectionCertStoreParameters(pool)));
            built =
                    (PKIXCertPathBuilderResult)
                            CertPathBuilder.getInstance("PKIX").build(parameters);
        } catch (CertPathBuilderException e) {
            throw untrusted(
                    "this certificate is not under this cluster's client CA (no valid path to"
                            + " it): enroll the certificate the cluster's client CA issued to you,"
                            + " with any CA between them");
        } catch (InvalidAlgorithmParameterException e) {
            throw new IllegalStateException("PKIX parameters", e);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PKIX", e);
        }

        for (Certificate c : built.getCertPath().getCertificates()) {
            if (c instanceof X509Certificate x && signedBy(x, intermediate)) {
                throw untrusted("this certificate comes from this UI's own issuer");
            }
        }

        List<String> usages;

        try {
            usages = leaf.getExtendedKeyUsage();
        } catch (CertificateParsingException e) {
            throw untrusted("the certificate's extended key usage cannot be read");
        }

        if (usages != null && !usages.contains(CLIENT_AUTH)) {
            throw untrusted(
                    "the certificate's extended key usage does not allow client authentication"
                            + " (clientAuth)");
        }
    }

    /**
     * The leaf's principal by the server's rule (a {@code spiffe://} URI name, not under {@code
     * /node/}), in the cluster's trust domain and inside the intermediate's name constraint.
     *
     * @param leaf the leaf
     * @param trustDomain the cluster's trust domain
     * @param nameConstraint the intermediate's permitted URI hosts, comma separated, or null
     * @return the SPIFFE ID
     * @throws RefusedException NO_SPIFFE_ID, OUTSIDE_TRUST_DOMAIN
     */
    public static String principal(
            X509Certificate leaf, String trustDomain, String nameConstraint) {
        String spiffeId =
                SpiffeIds.principal(leaf)
                        .orElseThrow(() ->
                                new RefusedException(
                                        RefusedException.Reason.NO_SPIFFE_ID,
                                        "the certificate has no SPIFFE ID the server takes as a"
                                                + " principal: a URI name"
                                                + " spiffe://<domain>/<path>, printable, at most"
                                                + " 2048 bytes, not under /node/"));
        String domain = SpiffeIds.trustDomain(spiffeId);

        if (!domain.equals(trustDomain)) {
            throw outside(
                    "the certificate's trust domain "
                            + domain
                            + " is not this cluster's ("
                            + trustDomain
                            + ")");
        }

        if (nameConstraint != null && !permitted(domain, nameConstraint)) {
            throw outside(
                    "the certificate's trust domain "
                            + domain
                            + " is outside this cluster's issuer's name constraint ("
                            + nameConstraint
                            + ")");
        }

        return spiffeId;
    }

    /**
     * The leaf's dates, as an upload's.
     *
     * @param leaf the leaf
     * @param now now
     * @throws RefusedException EXPIRED, NOT_YET_VALID
     */
    public static void dates(X509Certificate leaf, Instant now) {
        if (!leaf.getNotAfter().toInstant().isAfter(now)) {
            throw new RefusedException(
                    RefusedException.Reason.EXPIRED,
                    "the certificate expired at " + leaf.getNotAfter().toInstant());
        }

        if (leaf.getNotBefore().toInstant().isAfter(now.plus(SKEW))) {
            throw new RefusedException(
                    RefusedException.Reason.NOT_YET_VALID,
                    "the certificate is valid from " + leaf.getNotBefore().toInstant());
        }
    }

    /**
     * What is stored and shown of an enrolled certificate.
     *
     * @param chain the chain, leaf first
     * @param spiffeId its principal
     * @return the description
     */
    public static CertificateInfo info(List<X509Certificate> chain, String spiffeId) {
        X509Certificate leaf = chain.get(0);
        return CertificateInfo.builder()
                .spiffeId(spiffeId)
                .subject(leaf.getSubjectX500Principal().getName())
                .issuer(leaf.getIssuerX500Principal().getName())
                .serialNumber(leaf.getSerialNumber().toString(16))
                .notBefore(leaf.getNotBefore().toInstant())
                .notAfter(leaf.getNotAfter().toInstant())
                .fingerprintSha256(CertificateUploadServiceImpl.fingerprint(leaf))
                .chainLength(chain.size())
                .keyAlgorithm(CertificateUploadServiceImpl.keyAlgorithm(leaf.getPublicKey()))
                .build();
    }

    /**
     * Whether a trust domain is inside a name constraint: as OpenSSL matches a URI's host, an entry
     * is the host itself, or with a leading dot any host below it.
     */
    private static boolean permitted(String domain, String nameConstraint) {
        for (String entry : nameConstraint.split(",")) {
            String e = entry.trim();

            if (e.equals(domain) || (e.startsWith(".") && domain.endsWith(e))) {
                return true;
            }
        }

        return false;
    }

    /** Now, or the nearest instant within the leaf's validity. */
    private static Instant within(X509Certificate leaf, Instant now) {
        Instant from = leaf.getNotBefore().toInstant();
        Instant to = leaf.getNotAfter().toInstant();

        if (now.isBefore(from)) {
            return from;
        }

        return now.isAfter(to) ? to : now;
    }

    private static boolean signedBy(X509Certificate c, X509Certificate issuer) {
        if (!c.getIssuerX500Principal().equals(issuer.getSubjectX500Principal())) {
            return false;
        }

        try {
            c.verify(issuer.getPublicKey());
            return true;
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    private static RefusedException invalid(String message) {
        return new RefusedException(RefusedException.Reason.CERTIFICATE_INVALID, message);
    }

    private static RefusedException untrusted(String message) {
        return new RefusedException(RefusedException.Reason.UNTRUSTED_CERTIFICATE, message);
    }

    private static RefusedException outside(String message) {
        return new RefusedException(RefusedException.Reason.OUTSIDE_TRUST_DOMAIN, message);
    }
}
