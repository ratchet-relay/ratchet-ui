package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.security.Authorities;

/**
 * Who is a UI admin: a user holding a certificate with {@code admin} on {@code *} (the one in use
 * is {@code UiAdminServiceImpl}). Asked at each request of a signed-in, active user; the answer
 * gives the session the {@link Authorities#ADMIN} authority.
 */
public interface UiAdminService {

    /**
     * Whether a user is a UI admin.
     *
     * @param userId the user, active
     * @return true for an admin
     */
    boolean isAdmin(long userId);
}
