package com.ratchetrelay.ui.security;

import org.springframework.security.core.Authentication;

/** The principal an OAuth2 sign-in ends with: it carries the session's own authentication. */
public interface SignedIn {

    /**
     * @return the authentication the session keeps (a {@link SessionUser} and its authorities)
     */
    Authentication session();
}
