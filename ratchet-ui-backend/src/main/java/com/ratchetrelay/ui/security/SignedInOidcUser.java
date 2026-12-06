package com.ratchetrelay.ui.security;

import java.io.Serial;
import java.util.Objects;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/**
 * An OIDC sign-in that found its user. Replaced by {@link #session()} as soon as the sign-in
 * succeeds.
 */
public final class SignedInOidcUser extends DefaultOidcUser implements SignedIn {

    @Serial private static final long serialVersionUID = 1L;

    private final Authentication session;

    SignedInOidcUser(OidcUser user, Authentication session) {
        super(session.getAuthorities(), user.getIdToken(), user.getUserInfo(), "sub");
        this.session = session;
    }

    @Override
    public Authentication session() {
        return session;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof SignedInOidcUser other
                && super.equals(o)
                && session.equals(other.session);
    }

    @Override
    public int hashCode() {
        return Objects.hash(super.hashCode(), session);
    }
}
