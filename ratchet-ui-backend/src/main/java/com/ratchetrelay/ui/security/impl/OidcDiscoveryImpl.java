package com.ratchetrelay.ui.security.impl;

import com.ratchetrelay.ui.exception.OidcDiscoveryException;
import com.ratchetrelay.ui.model.auth.OidcProvider;
import com.ratchetrelay.ui.security.OidcDiscovery;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The {@link OidcDiscovery} over the JDK HTTP client, with timeouts (5 s to connect, 10 s in all)
 * and a size limit (1 MiB). Addresses must use https; http only for {@code localhost}. Kept in
 * memory per issuer until read again.
 */
public final class OidcDiscoveryImpl implements OidcDiscovery {

    private static final Duration CONNECT = Duration.ofSeconds(5);
    private static final Duration REQUEST = Duration.ofSeconds(10);
    private static final int MAX_BYTES = 1024 * 1024;
    private static final Set<String> LOCAL = Set.of("localhost", "127.0.0.1", "[::1]");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final HttpClient http =
            HttpClient.newBuilder()
                    .connectTimeout(CONNECT)
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();
    private final Map<String, OidcProvider> known = new ConcurrentHashMap<>();

    /**
     * Checks an issuer: an absolute {@code https} URL (http for localhost), no query or fragment.
     *
     * @param issuer the issuer
     * @return the issuer, as given
     * @throws IllegalArgumentException when not valid
     */
    public static String checkIssuer(String issuer) {
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException("the issuer is needed");
        }

        URI uri;

        try {
            uri = new URI(issuer.strip());
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("the issuer is not a URL");
        }

        requireSecure(uri, "the issuer");

        if (uri.getRawQuery() != null
                || uri.getRawFragment() != null
                || uri.getRawUserInfo() != null) {
            throw new IllegalArgumentException("the issuer must have no query, fragment or user");
        }

        return issuer.strip();
    }

    @Override
    public OidcProvider discover(String issuer) {
        OidcProvider provider = read(checkIssuerFor(issuer));
        known.put(issuer, provider);
        return provider;
    }

    @Override
    public OidcProvider cached(String issuer) {
        OidcProvider provider = known.get(issuer);
        return provider != null ? provider : discover(issuer);
    }

    private static String checkIssuerFor(String issuer) {
        try {
            return checkIssuer(issuer);
        } catch (IllegalArgumentException e) {
            throw new OidcDiscoveryException(e.getMessage(), null);
        }
    }

    private OidcProvider read(String issuer) {
        URI location =
                URI.create(issuer.replaceAll("/+$", "") + "/.well-known/openid-configuration");
        HttpResponse<byte[]> response;

        try {
            response =
                    http.send(
                            HttpRequest.newBuilder(location)
                                    .timeout(REQUEST)
                                    .header("Accept", "application/json")
                                    .GET()
                                    .build(),
                            HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            throw new OidcDiscoveryException("cannot read " + location + ": " + describe(e), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new OidcDiscoveryException("interrupted while reading " + location, e);
        }

        if (response.statusCode() != 200) {
            throw new OidcDiscoveryException(
                    location + " answered HTTP " + response.statusCode(), null);
        }

        if (response.body().length > MAX_BYTES) {
            throw new OidcDiscoveryException(location + " is larger than 1 MiB", null);
        }

        JsonNode doc;

        try {
            doc = JSON.readTree(new String(response.body(), StandardCharsets.UTF_8));
        } catch (JacksonException e) {
            throw new OidcDiscoveryException(location + " is not JSON", e);
        }

        String said = text(doc, "issuer", location);

        if (!said.equals(issuer)) {
            throw new OidcDiscoveryException(
                    "the discovery document names the issuer \""
                            + said
                            + "\", not \""
                            + issuer
                            + "\": use exactly the issuer it names",
                    null);
        }

        String userInfo =
                doc.path("userinfo_endpoint").isString()
                        ? doc.get("userinfo_endpoint").asString()
                        : null;
        return new OidcProvider(
                issuer,
                endpoint(doc, "authorization_endpoint", location),
                endpoint(doc, "token_endpoint", location),
                endpoint(doc, "jwks_uri", location),
                userInfo == null ? null : secure(userInfo, "userinfo_endpoint", location));
    }

    private static String text(JsonNode doc, String field, URI location) {
        JsonNode node = doc.get(field);

        if (node == null || !node.isString() || node.asString().isBlank()) {
            throw new OidcDiscoveryException(location + " has no " + field, null);
        }

        return node.asString();
    }

    private static URI endpoint(JsonNode doc, String field, URI location) {
        return secure(text(doc, field, location), field, location);
    }

    private static URI secure(String value, String field, URI location) {
        try {
            URI uri = new URI(value);
            requireSecure(uri, field);
            return uri;
        } catch (URISyntaxException | IllegalArgumentException e) {
            throw new OidcDiscoveryException(
                    location + ": " + field + " is not a usable URL: " + e.getMessage(), e);
        }
    }

    private static void requireSecure(URI uri, String what) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost();

        if (host == null || !uri.isAbsolute()) {
            throw new IllegalArgumentException(what + " must be an absolute URL with a host");
        }

        boolean local = LOCAL.contains(host.toLowerCase(Locale.ROOT));

        if (!scheme.equals("https") && !(scheme.equals("http") && local)) {
            throw new IllegalArgumentException(what + " must use https (http only for localhost)");
        }
    }

    private static String describe(IOException e) {
        String m = e.getMessage();
        return e.getClass().getSimpleName() + (m == null || m.isBlank() ? "" : " " + m);
    }
}
