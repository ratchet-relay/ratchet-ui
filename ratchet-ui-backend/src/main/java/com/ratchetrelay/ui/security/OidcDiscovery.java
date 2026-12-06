package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.exception.OidcDiscoveryException;
import com.ratchetrelay.ui.model.auth.OidcProvider;

/** Reads OpenID Connect discovery documents ({@code <issuer>/.well-known/openid-configuration}). */
public interface OidcDiscovery {

    /**
     * Reads the document now and keeps it.
     *
     * @param issuer the issuer
     * @return what it says
     * @throws OidcDiscoveryException when it cannot be read or is not valid for this issuer
     */
    OidcProvider discover(String issuer);

    /**
     * The document read before, or read now when there is none.
     *
     * @param issuer the issuer
     * @return what it says
     * @throws OidcDiscoveryException when it cannot be read or is not valid for this issuer
     */
    OidcProvider cached(String issuer);
}
