package com.ratchetrelay.ui.auth;

/** The authorities a session can hold. */
public final class Authorities {

    /** A setup session, opened with the setup token. Kept when that session signs in (wizard step 8). */
    public static final String SETUP = "SETUP";
    /** A signed-in, active user: every {@code /api} path once setup is finished. */
    public static final String USER = "USER";
    /** A signed-in user waiting for approval: only its own session. */
    public static final String PENDING = "PENDING";

    private Authorities() {
    }
}
