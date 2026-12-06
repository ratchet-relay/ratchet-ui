package com.ratchetrelay.ui.model.setup;

import com.ratchetrelay.ui.exception.SetupException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;

/**
 * The public URL of the UI: scheme, host and port only. OAuth redirect URIs and the WebAuthn
 * relying party id come from it, so changing it later breaks every passkey.
 */
public final class PublicUrl {

    private static final Set<String> LOCAL = Set.of("localhost", "127.0.0.1", "[::1]");

    private final String value;
    private final String host;

    private PublicUrl(String value, String host) {
        this.value = value;
        this.host = host;
    }

    /**
     * Reads and checks a URL: {@code https}, or {@code http} for {@code localhost}; a host; no
     * user, path, query or fragment (a trailing {@code /} is dropped).
     *
     * @param text the URL
     * @return the URL in its normal form, {@code https://host[:port]}
     * @throws SetupException {@link SetupException.Reason#INVALID} when a rule is broken
     */
    public static PublicUrl parse(String text) {
        if (text == null || text.isBlank()) {
            throw invalid("the public URL is empty");
        }

        URI uri;

        try {
            uri = new URI(text.strip());
        } catch (URISyntaxException e) {
            throw invalid("the public URL is not a URL: " + e.getReason());
        }

        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? null : uri.getHost().toLowerCase(Locale.ROOT);

        if (host == null || host.isEmpty()) {
            throw invalid("the public URL needs a host, as in https://ratchet.example.com");
        }

        if (!scheme.equals("https") && !(scheme.equals("http") && LOCAL.contains(host))) {
            throw invalid("the public URL must use https (http only for localhost)");
        }

        if (uri.getRawUserInfo() != null) {
            throw invalid("the public URL must not hold a user name");
        }

        String path = uri.getRawPath();

        if (path != null && !path.isEmpty() && !path.equals("/")) {
            throw invalid(
                    "the public URL must not have a path: the UI is served at the root of its host");
        }

        if (uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw invalid("the public URL must not have a query or a fragment");
        }

        int port = uri.getPort();
        boolean defaultPort =
                port == -1
                        || (scheme.equals("https") && port == 443)
                        || (scheme.equals("http") && port == 80);
        String value = scheme + "://" + host + (defaultPort ? "" : ":" + port);
        return new PublicUrl(value, host);
    }

    /**
     * @return the URL, {@code https://host[:port]}
     */
    public String value() {
        return value;
    }

    /**
     * @return the WebAuthn relying party id: the host
     */
    public String relyingPartyId() {
        return host;
    }

    /**
     * @return the OAuth redirect URI pattern for the login methods
     */
    public String redirectUriTemplate() {
        return value + "/login/oauth2/code/{registrationId}";
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof PublicUrl other && value.equals(other.value);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    public String toString() {
        return value;
    }

    private static SetupException invalid(String message) {
        return new SetupException(SetupException.Reason.INVALID, message);
    }
}
