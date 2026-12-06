package com.ratchetrelay.ui.config;

import java.net.URI;
import java.util.Objects;
import org.springframework.core.env.Environment;

/**
 * Where GitHub is: {@code ratchet.ui.github.authorization-uri}, {@code .token-uri} and {@code
 * .api-uri}, github.com by default. Tests point them at a fake.
 */
public final class GitHubEndpoints {

    /** The property prefix. */
    public static final String PREFIX = "ratchet.ui.github";

    private final URI authorizationUri;
    private final URI tokenUri;
    private final URI apiUri;

    /**
     * @param authorizationUri where the browser signs in
     * @param tokenUri where the code is exchanged
     * @param apiUri the REST API (no trailing slash)
     */
    public GitHubEndpoints(URI authorizationUri, URI tokenUri, URI apiUri) {
        this.authorizationUri = Objects.requireNonNull(authorizationUri, "authorizationUri");
        this.tokenUri = Objects.requireNonNull(tokenUri, "tokenUri");
        this.apiUri = Objects.requireNonNull(apiUri, "apiUri");
    }

    /**
     * Reads the endpoints; github.com where not set.
     *
     * @param environment the environment
     * @return the endpoints
     * @throws IllegalStateException when one is not a URL (the start stops)
     */
    public static GitHubEndpoints read(Environment environment) {
        return new GitHubEndpoints(
                uri(environment, "authorization-uri", "https://github.com/login/oauth/authorize"),
                uri(environment, "token-uri", "https://github.com/login/oauth/access_token"),
                uri(environment, "api-uri", "https://api.github.com"));
    }

    /**
     * @return where the browser signs in
     */
    public URI authorizationUri() {
        return authorizationUri;
    }

    /**
     * @return where the code is exchanged
     */
    public URI tokenUri() {
        return tokenUri;
    }

    /**
     * @return the REST API
     */
    public URI apiUri() {
        return apiUri;
    }

    /**
     * @return the namespace of GitHub user ids in {@code user_login.provider}: the API address
     */
    public String provider() {
        return apiUri.toString();
    }

    private static URI uri(Environment environment, String name, String fallback) {
        String value =
                environment
                        .getProperty(PREFIX + "." + name, fallback)
                        .strip()
                        .replaceAll("/+$", "");

        try {
            URI uri = URI.create(value);

            if (!uri.isAbsolute() || uri.getHost() == null) {
                throw new IllegalArgumentException("not an absolute URL");
            }

            return uri;
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "Cannot start: " + PREFIX + "." + name + ": " + e.getMessage(), e);
        }
    }

    @Override
    public String toString() {
        return "GitHubEndpoints{" + apiUri + "}";
    }
}
