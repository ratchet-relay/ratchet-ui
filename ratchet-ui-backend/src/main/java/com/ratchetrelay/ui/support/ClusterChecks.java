package com.ratchetrelay.ui.support;

import com.ratchetrelay.client.NodeAddress;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.cluster.AddressMapping;
import com.ratchetrelay.ui.model.cluster.ClusterDefinition;
import com.ratchetrelay.ui.service.impl.CertificateUploadServiceImpl;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Checks a {@link ClusterDefinition} (u3.md section 2) and gives it in its stored form. */
public final class ClusterChecks {

    /** The most nodes. */
    public static final int MAX_NODES = 16;

    /** The most address mappings. */
    public static final int MAX_MAPPINGS = 64;

    /** The most server CA certificates. */
    public static final int MAX_CAS = 10;

    /** The longest name. */
    public static final int MAX_NAME = 100;

    /** The longest trust domain (the DNS limit). */
    public static final int MAX_TRUST_DOMAIN = 253;

    private static final String SPIFFE = "spiffe://";
    private static final Pattern TRUST_DOMAIN = Pattern.compile("[a-z0-9._-]+");

    private ClusterChecks() {}

    /**
     * Checks a definition.
     *
     * @param d the definition as given
     * @return the definition with the name trimmed, addresses in the SDK's form and the CA in plain
     *     PEM
     * @throws RefusedException INVALID, with what is wrong
     */
    public static ClusterDefinition check(ClusterDefinition d) {
        String name = d.name().strip();

        if (name.isEmpty() || name.length() > MAX_NAME) {
            throw invalid("name: 1 to 100 characters");
        }

        if (d.nodes().isEmpty() || d.nodes().size() > MAX_NODES) {
            throw invalid("nodes: 1 to 16 host:port addresses");
        }

        List<String> nodes = new ArrayList<>();

        for (String n : d.nodes()) {
            String a = address(n, "nodes");

            if (nodes.contains(a)) {
                throw invalid("nodes: " + a + " is named twice");
            }

            nodes.add(a);
        }

        if (d.addressMap().size() > MAX_MAPPINGS) {
            throw invalid("addressMap: at most 64 entries");
        }

        List<AddressMapping> map = new ArrayList<>();
        Set<String> from = new HashSet<>();

        for (AddressMapping m : d.addressMap()) {
            String f = address(m.from(), "addressMap.from");

            if (!from.add(f)) {
                throw invalid("addressMap: " + f + " is mapped twice");
            }

            map.add(new AddressMapping(f, address(m.to(), "addressMap.to")));
        }

        List<X509Certificate> cas = serverCas(d.serverCa());
        String identity =
                d.serverIdentity().map(String::strip).filter(s -> !s.isEmpty()).orElse(null);

        if (identity != null) {
            checkIdentity(identity);
        }

        String domain = d.trustDomain().map(String::strip).filter(s -> !s.isEmpty()).orElse(null);

        if (domain != null) {
            checkTrustDomain(domain);

            if (identity != null && !SpiffeIds.trustDomain(identity).equals(domain)) {
                throw invalid(
                        "trustDomain: "
                                + domain
                                + " is not the trust domain of serverIdentity ("
                                + SpiffeIds.trustDomain(identity)
                                + ")");
            }
        }

        return ClusterDefinition.builder()
                .name(name)
                .nodes(nodes)
                .serverCa(Pem.encode(cas))
                .serverIdentity(identity)
                .trustDomain(domain)
                .addressMap(map)
                .build();
    }

    /**
     * The server identity a checked definition gives: its own, else any node of its trust domain.
     *
     * @param d a checked definition
     * @return the identity, empty when neither is given
     */
    public static Optional<String> identity(ClusterDefinition d) {
        return d.serverIdentity().or(() -> d.trustDomain().map(t -> SPIFFE + t + "/node/*"));
    }

    /**
     * The server CA certificates of a PEM text: 1 to 10, each a CA.
     *
     * @param pem the text
     * @return the certificates
     * @throws RefusedException INVALID when they do not check
     */
    public static List<X509Certificate> serverCas(String pem) {
        List<X509Certificate> cas;

        try {
            cas = Pem.certificates(pem, "serverCa");
        } catch (RefusedException e) {
            throw invalid(e.getMessage());
        }

        if (cas.size() > MAX_CAS) {
            throw invalid("serverCa: at most 10 certificates");
        }

        for (X509Certificate c : cas) {
            if (c.getBasicConstraints() < 0) {
                throw invalid(
                        "serverCa: "
                                + c.getSubjectX500Principal().getName()
                                + " is not a CA certificate");
            }
        }

        return cas;
    }

    /**
     * The SHA-256 fingerprints of the server CA certificates, for the audit log.
     *
     * @param pem the stored PEM
     * @return the fingerprints, comma separated
     */
    public static String caFingerprints(String pem) {
        List<String> out = new ArrayList<>();

        for (X509Certificate c : Pem.certificates(pem, "serverCa")) {
            out.add(CertificateUploadServiceImpl.fingerprint(c));
        }

        return String.join(",", out);
    }

    /**
     * The identity proposed for a cluster from a user's SPIFFE ID: any node of the same trust
     * domain.
     *
     * @param spiffeId the user's SPIFFE ID
     * @return {@code spiffe://<domain>/node/*}
     */
    public static String identityFor(String spiffeId) {
        return SPIFFE + SpiffeIds.trustDomain(spiffeId) + "/node/*";
    }

    /**
     * The SDK's rule for a server identity: a SPIFFE ID with a domain and a path, {@code *} only
     * last.
     */
    private static void checkIdentity(String pattern) {
        if (!pattern.startsWith(SPIFFE) || pattern.length() > SpiffeIds.MAX_BYTES) {
            throw invalid(
                    "serverIdentity: a SPIFFE ID or pattern (spiffe://domain/path), at most 2048 characters");
        }

        int star = pattern.indexOf('*');

        if (star >= 0 && star != pattern.length() - 1) {
            throw invalid("serverIdentity: '*' may only end the pattern");
        }

        int slash = pattern.indexOf('/', SPIFFE.length());

        if (slash <= SPIFFE.length()) {
            throw invalid("serverIdentity: a trust domain and a path are needed");
        }

        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);

            if (c <= ' ' || c >= 0x7f) {
                throw invalid("serverIdentity: printable ASCII without spaces only");
            }
        }
    }

    /**
     * A trust domain as SPIFFE names it: lower-case letters, digits, {@code .}, {@code -} and
     * {@code _}.
     */
    private static void checkTrustDomain(String domain) {
        if (domain.length() > MAX_TRUST_DOMAIN || !TRUST_DOMAIN.matcher(domain).matches()) {
            throw invalid(
                    "trustDomain: lower-case letters, digits, '.', '-' and '_', at most "
                            + MAX_TRUST_DOMAIN
                            + " characters (such as example.org)");
        }
    }

    private static String address(String value, String field) {
        if (value == null) {
            throw invalid(field + ": host:port is needed");
        }

        try {
            return NodeAddress.parse(value.strip()).toString();
        } catch (IllegalArgumentException e) {
            throw invalid(field + ": " + e.getMessage());
        }
    }

    private static RefusedException invalid(String message) {
        return new RefusedException(RefusedException.Reason.INVALID, message);
    }
}
