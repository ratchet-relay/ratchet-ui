package com.ratchetrelay.ui.model.auth;

/** Under which rules a sign-in or a registration runs. */
public enum SignInMode {
    /** Setup is finished: the registration mode and the allowed domains decide. */
    NORMAL,
    /**
     * The wizard's first account, from a setup session: the first user is made active whatever the
     * registration mode; once a user exists, no other is made until setup finishes (the allowed
     * domains still apply).
     */
    FIRST_ACCOUNT
}
