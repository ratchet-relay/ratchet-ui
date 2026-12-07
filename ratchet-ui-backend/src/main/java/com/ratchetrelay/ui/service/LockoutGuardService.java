package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.model.user.AllowedDomains;

/**
 * Refuses a change to how people sign in that would stop the user making it from signing in: in
 * setup the first account, after setup the admin. The user can still sign in when at least one of
 * its logins still works afterward: a provider login whose method stays enabled and whose verified
 * address the domain list admits; a local login while local accounts stay on (its address confirmed
 * when they need one); passkey sign-in, while that method stays on, with a ready passkey. Only the
 * caller is protected: a change that shuts others out is the admin's choice.
 */
public interface LockoutGuardService {

    /**
     * Before a login method is disabled or deleted.
     *
     * @param userId the user making the change
     * @param slug the method
     * @param enabledAfter whether it stays enabled (false for a delete)
     * @throws com.ratchetrelay.ui.exception.RefusedException LOCKS_YOU_OUT
     */
    void checkMethod(long userId, String slug, boolean enabledAfter);

    /**
     * Before the allowed domains change.
     *
     * @param userId the user making the change
     * @param after the domains that would be in force
     * @throws com.ratchetrelay.ui.exception.RefusedException LOCKS_YOU_OUT
     */
    void checkDomains(long userId, AllowedDomains after);

    /**
     * Before the verification for local accounts changes.
     *
     * @param userId the user making the change
     * @param after whether the setting would be on
     * @throws com.ratchetrelay.ui.exception.RefusedException LOCKS_YOU_OUT
     */
    void checkLocalEmailVerification(long userId, boolean after);
}
