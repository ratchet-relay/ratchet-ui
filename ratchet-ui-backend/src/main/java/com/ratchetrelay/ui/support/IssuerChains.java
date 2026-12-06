package com.ratchetrelay.ui.support;

import com.ratchetrelay.ui.crypto.IssuerKey;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.issuer.CheckedIssuerChain;
import com.ratchetrelay.ui.service.impl.CertificateUploadServiceImpl;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.cert.CertificateParsingException;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.bouncycastle.asn1.ASN1Primitive;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralSubtree;
import org.bouncycastle.asn1.x509.NameConstraints;
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils;

/**
 * The checks of an issuer's signed chain (u5.md section 2.2), as the operator uploads it: {@code
 * NAME-chain.pem} of {@code rr_certgen intermediate}, the intermediate first, then the client CA
 * (and any CA above it). The first check that fails refuses with a plain reason, never quoting a
 * key or a certificate. Also the command and file names given to the operator (section 2.1).
 */
public final class IssuerChains {

    /** The fewest certificates: the intermediate and the client CA. */
    public static final int MIN_CERTIFICATES = 2;

    /** The most certificates: as deep as the server verifies a client chain. */
    public static final int MAX_CERTIFICATES = 4;

    /** The clock skew allowed at the start of validity. */
    public static final Duration SKEW = Duration.ofMinutes(5);

    /** The warning of an intermediate without a name constraint. */
    public static final String NO_CONSTRAINT =
            "no --domain: this issuer can mint IDs in any trust domain";

    private static final String CERTIFICATE = "CERTIFICATE";
    private static final String CLIENT_AUTH = "1.3.6.1.5.5.7.3.2";
    private static final String ANY_USAGE = "2.5.29.37.0";
    private static final int KEY_CERT_SIGN = 5;
    private static final String FILE_PREFIX = "ratchet-ui-";
    private static final int MAX_SLUG = 64 - FILE_PREFIX.length();

    private IssuerChains() {}

    /**
     * Checks a signed chain against the key that waits for it.
     *
     * @param pem the uploaded PEM text
     * @param waitingKeySha256 the SHA-256 of the waiting key's public key, hex
     * @param now now
     * @param bannerWindow how long before its end an intermediate shows the banner; less left is
     *     accepted with a warning
     * @return the checked chain
     * @throws RefusedException ISSUER_INVALID or ISSUER_KEY_MISMATCH
     */
    public static CheckedIssuerChain check(
            String pem, String waitingKeySha256, Instant now, Duration bannerWindow) {
        List<X509Certificate> chain = parse(pem);
        X509Certificate intermediate = chain.get(0);

        if (!Objects.equals(
                IssuerKey.publicKeySha256(intermediate.getPublicKey()), waitingKeySha256)) {
            throw new RefusedException(
                    RefusedException.Reason.ISSUER_KEY_MISMATCH,
                    "this certificate was signed for another request: upload the chain signed for"
                            + " the waiting key's CSR");
        }

        checkIntermediate(intermediate);
        checkSignatures(chain);
        X509Certificate anchor = chain.get(chain.size() - 1);
        List<String> warnings = new ArrayList<>();
        checkDates(chain, now, bannerWindow, warnings);
        String constraint = nameConstraint(intermediate);

        if (constraint == null) {
            warnings.add(NO_CONSTRAINT);
        }

        List<X509Certificate> above = chain.subList(1, chain.size());
        return CheckedIssuerChain.builder()
                .intermediate(intermediate)
                .above(above)
                .certificatePem(Pem.encode(List.of(intermediate)))
                .chainPem(Pem.encode(above))
                .fingerprint(CertificateUploadServiceImpl.fingerprint(intermediate))
                .anchorFingerprint(CertificateUploadServiceImpl.fingerprint(anchor))
                .nameConstraint(constraint)
                .warnings(warnings)
                .build();
    }

    /**
     * The warning of an intermediate that ends within the banner window.
     *
     * @param notAfter its end
     * @param now now
     * @return the warning
     */
    public static String endsSoon(Instant notAfter, Instant now) {
        long days = Math.max(0, Duration.between(now, notAfter).toDays());
        return "this issuer ends in "
                + days
                + (days == 1 ? " day" : " days")
                + ", at "
                + notAfter
                + ": rekey and have a new chain signed before then";
    }

    /**
     * The base name of the operator's files for a cluster: {@code ratchet-ui-} and the cluster's
     * name in letters, digits, {@code .}, {@code _} and {@code -} (lower case), at most 64 bytes in
     * all (the limit of a CN).
     *
     * @param cluster the cluster
     * @return the name, such as {@code ratchet-ui-prod}
     */
    public static String fileBase(Cluster cluster) {
        String slug =
                cluster.name()
                        .toLowerCase(Locale.ROOT)
                        .replaceAll("[^a-z0-9._-]+", "-")
                        .replaceAll("-{2,}", "-")
                        .replaceAll("^[-.]+|[-.]+$", "");

        if (slug.length() > MAX_SLUG) {
            slug = slug.substring(0, MAX_SLUG).replaceAll("[-.]+$", "");
        }

        return FILE_PREFIX + (slug.isEmpty() ? "cluster-" + cluster.id() : slug);
    }

    /**
     * The trust domain the UI knows for a cluster: that of its server identity.
     *
     * @param cluster the cluster
     * @return the domain
     */
    public static String trustDomain(Cluster cluster) {
        return SpiffeIds.trustDomain(cluster.serverIdentity());
    }

    /**
     * The command the operator runs on a node to sign a cluster's CSR (u5.md section 2.1).
     *
     * @param cluster the cluster
     * @return {@code rr_certgen intermediate --csr=NAME.csr --name=NAME --domain=DOMAIN}
     */
    public static String command(Cluster cluster) {
        String name = fileBase(cluster);
        return "rr_certgen intermediate --csr="
                + name
                + ".csr --name="
                + name
                + " --domain="
                + trustDomain(cluster);
    }

    /**
     * What the operator signs, said plainly.
     *
     * @param cluster the cluster
     * @return the notice
     */
    public static String notice(Cluster cluster) {
        return "Save the CSR as "
                + fileBase(cluster)
                + ".csr, run the command on a node of the cluster and upload "
                + fileBase(cluster)
                + "-chain.pem. The holder of this key can make "
                + "any client ID in the trust domain "
                + trustDomain(cluster)
                + ", admin IDs included, until the intermediate expires: the server has no"
                + " revocation, so keep --days short.";
    }

    /** 1. Two to four CERTIFICATE blocks, each X.509; nothing else. */
    private static List<X509Certificate> parse(String pem) {
        List<Pem.Block> blocks;

        try {
            blocks = Pem.blocks(pem, "chain");
        } catch (RefusedException e) {
            throw invalid(e.getMessage());
        }

        List<X509Certificate> out = new ArrayList<>();

        for (Pem.Block b : blocks) {
            if (!b.label().equals(CERTIFICATE)) {
                throw invalid(
                        "chain: only CERTIFICATE blocks are expected, not "
                                + b.label()
                                + " blocks");
            }

            try {
                out.add(Pem.certificate(b.der(), "chain"));
            } catch (RefusedException e) {
                throw invalid(e.getMessage());
            }
        }

        if (out.isEmpty()) {
            throw invalid("chain: no PEM certificate (-----BEGIN CERTIFICATE-----) found");
        }

        if (out.size() < MIN_CERTIFICATES) {
            throw invalid(
                    "chain: one certificate only: upload NAME-chain.pem (the intermediate, then the"
                            + " client CA), not NAME.crt");
        }

        if (out.size() > MAX_CERTIFICATES) {
            throw invalid("chain: at most " + MAX_CERTIFICATES + " certificates");
        }

        return out;
    }

    /** 3. A CA that signs no further CA, may sign certificates, and is for clients. */
    private static void checkIntermediate(X509Certificate c) {
        int pathLength = c.getBasicConstraints();

        if (pathLength < 0) {
            throw invalid("the first certificate is not a CA (basicConstraints CA:TRUE)");
        }

        if (pathLength != 0) {
            throw invalid(
                    "the first certificate must sign no further CA (basicConstraints pathlen:0)");
        }

        boolean[] usage = c.getKeyUsage();

        if (usage == null || usage.length <= KEY_CERT_SIGN || !usage[KEY_CERT_SIGN]) {
            throw invalid("the first certificate may not sign certificates (keyUsage keyCertSign)");
        }

        List<String> eku;

        try {
            eku = c.getExtendedKeyUsage();
        } catch (CertificateParsingException e) {
            throw invalid("the first certificate's extendedKeyUsage does not parse");
        }

        if (eku != null && !eku.contains(CLIENT_AUTH) && !eku.contains(ANY_USAGE)) {
            throw invalid(
                    "the first certificate is not for clients (its extendedKeyUsage lacks"
                            + " clientAuth)");
        }
    }

    /**
     * 4. Each signed by the next; every one above the intermediate a CA whose path length leaves
     * room for the CAs below it (owner, U5b-2: a client CA with pathlen:0 is refused).
     */
    private static void checkSignatures(List<X509Certificate> chain) {
        for (int i = 0; i < chain.size() - 1; i++) {
            X509Certificate c = chain.get(i);
            X509Certificate issuer = chain.get(i + 1);

            if (issuer.getBasicConstraints() < 0) {
                throw invalid("certificate " + (i + 2) + " is not a CA (basicConstraints CA:TRUE)");
            }

            // Every certificate below it is a CA (the intermediate and those between): a path
            // length under their count leaves no leaf of the intermediate valid.
            if (issuer.getBasicConstraints() < i + 1) {
                throw invalid(
                        (i == 0 ? "the client CA" : "certificate " + (i + 2))
                                + " allows "
                                + (issuer.getBasicConstraints() == 0
                                        ? "no intermediate below it (pathlen:0)"
                                        : "only "
                                                + issuer.getBasicConstraints()
                                                + " CA below it (pathlen:"
                                                + issuer.getBasicConstraints()
                                                + ")")
                                + ": no certificate this issuer signs could connect; the"
                                + " operator must sign with CAs made without a path length,"
                                + " or with one that leaves room for the CAs below (pathlen:"
                                + (i + 1)
                                + " or more here)");
            }

            if (!c.getIssuerX500Principal().equals(issuer.getSubjectX500Principal())) {
                throw invalid(
                        "certificate "
                                + (i + 1)
                                + " is not issued by certificate "
                                + (i + 2)
                                + ": give the chain in order, the intermediate first");
            }

            try {
                c.verify(issuer.getPublicKey());
            } catch (GeneralSecurityException e) {
                throw invalid(
                        "certificate "
                                + (i + 1)
                                + " is not signed by certificate "
                                + (i + 2)
                                + "'s key");
            }
        }
    }

    /** 5. Valid now (with skew), the intermediate not past the anchor; a near end warned. */
    private static void checkDates(
            List<X509Certificate> chain,
            Instant now,
            Duration bannerWindow,
            List<String> warnings) {
        for (int i = 0; i < chain.size(); i++) {
            X509Certificate c = chain.get(i);

            if (c.getNotBefore().toInstant().isAfter(now.plus(SKEW))) {
                throw invalid(
                        "certificate "
                                + (i + 1)
                                + " is not valid yet (from "
                                + c.getNotBefore().toInstant()
                                + ")");
            }

            if (!c.getNotAfter().toInstant().isAfter(now)) {
                throw invalid(
                        "certificate "
                                + (i + 1)
                                + " has expired (at "
                                + c.getNotAfter().toInstant()
                                + ")");
            }
        }

        Instant end = chain.get(0).getNotAfter().toInstant();
        Instant anchorEnd = chain.get(chain.size() - 1).getNotAfter().toInstant();

        if (end.isAfter(anchorEnd)) {
            throw invalid(
                    "the intermediate ends after the CA it chains to ("
                            + end
                            + " after "
                            + anchorEnd
                            + "): sign it with fewer --days");
        }

        if (end.isBefore(now.plus(bannerWindow))) {
            warnings.add(endsSoon(end, now));
        }
    }

    /**
     * 6. The trust domains its permitted URI subtrees allow, comma separated; null without a name
     * constraint or without URI subtrees.
     */
    private static String nameConstraint(X509Certificate c) {
        byte[] value = c.getExtensionValue(Extension.nameConstraints.getId());

        if (value == null) {
            return null;
        }

        NameConstraints constraints;

        try {
            ASN1Primitive parsed = JcaX509ExtensionUtils.parseExtensionValue(value);
            constraints = NameConstraints.getInstance(parsed);
        } catch (IOException | IllegalArgumentException e) {
            throw invalid("the first certificate's nameConstraints do not parse");
        }

        GeneralSubtree[] permitted = constraints.getPermittedSubtrees();

        if (permitted == null) {
            return null;
        }

        List<String> domains = new ArrayList<>();

        for (GeneralSubtree t : permitted) {
            GeneralName n = t.getBase();

            if (n.getTagNo() == GeneralName.uniformResourceIdentifier) {
                domains.add(n.getName().toString());
            }
        }

        return domains.isEmpty() ? null : String.join(",", domains);
    }

    private static RefusedException invalid(String message) {
        return new RefusedException(RefusedException.Reason.ISSUER_INVALID, message);
    }
}
