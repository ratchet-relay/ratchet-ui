package com.ratchetrelay.ui.security;

import java.io.Serial;
import java.io.Serializable;
import java.security.Principal;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * The principal of a signed-in session: the user's id, and the session version it signed in under
 * (a raised version ends the session). Everything else is read from the database.
 */
public final class SessionUser implements Principal, Serializable {

    @Serial private static final long serialVersionUID = 2L;

    private final long id;
    private final int version;

    /**
     * @param id the user's id
     * @param version the user's session version at sign-in
     */
    public SessionUser(long id, int version) {
        this.id = id;
        this.version = version;
    }

    /**
     * The signed-in user of an authentication.
     *
     * @param authentication the authentication, or null
     * @return the user, empty for none (no session, or a setup session only)
     */
    public static Optional<SessionUser> of(Authentication authentication) {
        return authentication != null && authentication.getPrincipal() instanceof SessionUser u
                ? Optional.of(u)
                : Optional.empty();
    }

    /**
     * @return the signed-in user of the current request, if any
     */
    public static Optional<SessionUser> current() {
        return of(SecurityContextHolder.getContext().getAuthentication());
    }

    /**
     * @return the user's id
     */
    public long id() {
        return id;
    }

    /**
     * @return the session version it signed in under
     */
    public int version() {
        return version;
    }

    @Override
    public String getName() {
        return "user-" + id;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof SessionUser other && other.id == id && other.version == version;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(id) * 31 + version;
    }

    @Override
    public String toString() {
        return getName();
    }
}
