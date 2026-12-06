package com.ratchetrelay.ui.support;

import java.nio.charset.StandardCharsets;
import java.security.cert.CertificateParsingException;
import java.security.cert.X509Certificate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * The principal the server takes from a client certificate ({@code conn_handshake.c}, {@code
 * client_principal}): the first URI name that starts with {@code spiffe://}, holds only printable
 * ASCII without spaces, has at most 2048 bytes, and is not under {@code spiffe://<domain>/node/}.
 */
public final class SpiffeIds {

    /** The longest SPIFFE ID the server takes. */
    public static final int MAX_BYTES = 2048;

    private static final String SCHEME = "spiffe://";
    private static final String NODE = "/node/";
    private static final int SAN_URI = 6;

    private SpiffeIds() {}

    /**
     * The principal of a client certificate.
     *
     * @param cert the certificate
     * @return the SPIFFE ID, empty when the server would find none
     */
    public static Optional<String> principal(X509Certificate cert) {
        Collection<List<?>> names;

        try {
            names = cert.getSubjectAlternativeNames();
        } catch (CertificateParsingException e) {
            return Optional.empty();
        }

        if (names == null) {
            return Optional.empty();
        }

        for (List<?> name : names) {
            if (name.size() >= 2
                    && Integer.valueOf(SAN_URI).equals(name.get(0))
                    && name.get(1) instanceof String uri
                    && isPrincipal(uri)) {
                return Optional.of(uri);
            }
        }

        return Optional.empty();
    }

    /**
     * Whether a URI passes the server's rule for a client principal.
     *
     * @param uri the URI
     * @return true when the server takes it
     */
    static boolean isPrincipal(String uri) {
        byte[] bytes = uri.getBytes(StandardCharsets.UTF_8);

        if (bytes.length <= SCHEME.length()
                || bytes.length > MAX_BYTES
                || !uri.startsWith(SCHEME)
                || isNodeId(uri)) {
            return false;
        }

        for (byte b : bytes) {
            if (b <= 0x20 || b >= 0x7f) {
                return false;
            }
        }

        return true;
    }

    /**
     * The trust domain of a SPIFFE ID.
     *
     * @param spiffeId the ID
     * @return the domain, such as {@code example.org}
     */
    public static String trustDomain(String spiffeId) {
        int slash = spiffeId.indexOf('/', SCHEME.length());
        return slash < 0
                ? spiffeId.substring(SCHEME.length())
                : spiffeId.substring(SCHEME.length(), slash);
    }

    private static boolean isNodeId(String uri) {
        int slash = uri.indexOf('/', SCHEME.length());
        return slash >= 0 && uri.startsWith(NODE, slash);
    }
}
