package com.ratchetrelay.ui.model.auth;

import java.net.URI;
import java.util.Objects;
import java.util.Optional;

/** What an OpenID Connect provider's discovery document says, as far as the UI uses it. */
public final class OidcProvider {

    private final String issuer;
    private final URI authorizationEndpoint;
    private final URI tokenEndpoint;
    private final URI jwksUri;
    private final URI userInfoEndpoint;

    /**
     * @param issuer the issuer, exactly as configured and as the document says
     * @param authorizationEndpoint where the browser signs in
     * @param tokenEndpoint where the code is exchanged
     * @param jwksUri the keys that sign ID tokens
     * @param userInfoEndpoint the user info endpoint, or null
     */
    public OidcProvider(
            String issuer,
            URI authorizationEndpoint,
            URI tokenEndpoint,
            URI jwksUri,
            URI userInfoEndpoint) {
        this.issuer = Objects.requireNonNull(issuer, "issuer");
        this.authorizationEndpoint =
                Objects.requireNonNull(authorizationEndpoint, "authorizationEndpoint");
        this.tokenEndpoint = Objects.requireNonNull(tokenEndpoint, "tokenEndpoint");
        this.jwksUri = Objects.requireNonNull(jwksUri, "jwksUri");
        this.userInfoEndpoint = userInfoEndpoint;
    }

    /**
     * @return the issuer
     */
    public String issuer() {
        return issuer;
    }

    /**
     * @return where the browser signs in
     */
    public URI authorizationEndpoint() {
        return authorizationEndpoint;
    }

    /**
     * @return where the code is exchanged
     */
    public URI tokenEndpoint() {
        return tokenEndpoint;
    }

    /**
     * @return the keys that sign ID tokens
     */
    public URI jwksUri() {
        return jwksUri;
    }

    /**
     * @return the user info endpoint
     */
    public Optional<URI> userInfoEndpoint() {
        return Optional.ofNullable(userInfoEndpoint);
    }

    @Override
    public String toString() {
        return "OidcProvider{" + issuer + "}";
    }
}
