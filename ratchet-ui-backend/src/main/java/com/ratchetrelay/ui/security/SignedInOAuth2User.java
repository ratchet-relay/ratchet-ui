package com.ratchetrelay.ui.security;

import java.io.Serial;
import java.util.Map;
import java.util.Objects;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;

/**
 * A GitHub sign-in that found its user. Replaced by {@link #session()} as soon as the sign-in
 * succeeds.
 */
public final class SignedInOAuth2User extends DefaultOAuth2User implements SignedIn {

    @Serial private static final long serialVersionUID = 1L;

    private final Authentication session;

    SignedInOAuth2User(String id, Authentication session) {
        super(session.getAuthorities(), Map.of("id", id), "id");
        this.session = session;
    }

    @Override
    public Authentication session() {
        return session;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof SignedInOAuth2User other
                && super.equals(o)
                && session.equals(other.session);
    }

    @Override
    public int hashCode() {
        return Objects.hash(super.hashCode(), session);
    }
}
