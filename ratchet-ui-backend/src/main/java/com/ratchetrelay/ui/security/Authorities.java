package com.ratchetrelay.ui.security;

import com.ratchetrelay.ui.service.UiAdminService;

/** The authorities a session can hold. */
public final class Authorities {

    /**
     * A setup session, opened with the setup token. Kept when that session signs in (wizard step
     * 9).
     */
    public static final String SETUP = "SETUP";

    /** A signed-in, active user: every {@code /api} path once setup is finished. */
    public static final String USER = "USER";

    /** A signed-in user waiting for approval: only its own session. */
    public static final String PENDING = "PENDING";

    /**
     * An active user whose password an admin set: only its own session, the password change and
     * sign-out, until it sets a new password. Held instead of {@link #USER}.
     */
    public static final String PASSWORD_CHANGE = "PASSWORD_CHANGE";

    /**
     * An active user that {@link UiAdminService} names: {@code /api/admin/**}. Held with {@link
     * #USER}.
     */
    public static final String ADMIN = "ADMIN";

    private Authorities() {}
}
