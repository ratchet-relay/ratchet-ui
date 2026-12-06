package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.model.auth.ExternalIdentity;
import com.ratchetrelay.ui.model.auth.SignInMode;
import com.ratchetrelay.ui.model.user.AppUser;

/**
 * Who may sign in, and the users that sign-ins make: registration (open or approval), the allowed
 * e-mail domains, linking by verified e-mail, local accounts. Every sign-in, failure, registration
 * and link is audited. The web layer decides the {@link SignInMode} and whether the login method is
 * on.
 */
public interface SignInService {

    /**
     * A sign-in through OIDC or GitHub. A known identity signs in its user; a new one with a
     * verified e-mail that a user without a local account already holds verified is linked to that
     * user (whose state does not change); otherwise a user is made: active with open registration
     * or in {@link SignInMode#FIRST_ACCOUNT}, pending with approval. With allowed domains set, only
     * a verified e-mail in one of them signs in.
     *
     * @param identity who the provider says signed in
     * @param mode the rules
     * @return the user, active or pending
     * @throws SignInRefusedException DOMAIN, EMAIL_NOT_VERIFIED, DISABLED, or SETUP (a second user
     *     during setup)
     */
    AppUser external(ExternalIdentity identity, SignInMode mode);

    /**
     * Makes a local account and its user: active with open registration or in {@link
     * SignInMode#FIRST_ACCOUNT}, pending with approval. The allowed domains do not apply.
     *
     * @param userName the user name
     * @param password the password; never kept, logged or audited
     * @param displayName the name shown, or null for the user name
     * @param mode the rules
     * @return the user
     * @throws com.ratchetrelay.ui.exception.RefusedException INVALID (name or password rules),
     *     EXISTS (name taken)
     * @throws SignInRefusedException SETUP (a second user during setup)
     */
    AppUser registerLocal(String userName, String password, String displayName, SignInMode mode);

    /**
     * A local sign-in. An unknown user name and a wrong password get the same answer. Five failures
     * a minute per user name, and per client address, then {@code LIMITED}.
     *
     * @param userName the user name as typed
     * @param password the password; never kept, logged or audited
     * @param client the client address
     * @return the user, active or pending
     * @throws SignInRefusedException WRONG_CREDENTIALS, LIMITED or DISABLED
     */
    AppUser local(String userName, String password, String client);

    /**
     * Signs in through a passkey already checked ({@link UnlockMethodService#signIn}): the user's
     * state decides.
     *
     * @param userId the passkey's user
     * @param passkeyId the passkey
     * @param client the client address
     * @return the user, active or pending
     * @throws SignInRefusedException DISABLED
     */
    AppUser passkey(long userId, long passkeyId, String client);

    /**
     * Checks a signed-in user's current password before a change to the account (its e-mail
     * address). Wrong passwords count against the same limits as local sign-ins and are audited
     * under the action.
     *
     * @param userId the user
     * @param password the current password; never kept, logged or audited
     * @param client the client address
     * @param action the audit action of a refusal
     * @throws SignInRefusedException WRONG_CREDENTIALS or LIMITED
     * @throws com.ratchetrelay.ui.exception.RefusedException NO_LOCAL_ACCOUNT
     */
    void checkPassword(long userId, String password, String client, String action);

    /**
     * A signed-in user changes its own password; clears "must change" and raises the user's session
     * version (its other sessions end; the caller keeps its own). Wrong current passwords count
     * against the same limits as local sign-ins.
     *
     * @param userId the user
     * @param currentPassword the current password; never kept, logged or audited
     * @param newPassword the new password; never kept, logged or audited
     * @param client the client address
     * @throws SignInRefusedException WRONG_CREDENTIALS or LIMITED
     * @throws com.ratchetrelay.ui.exception.RefusedException NO_LOCAL_ACCOUNT, or INVALID (rules,
     *     or the same password)
     */
    void changePassword(long userId, String currentPassword, String newPassword, String client);
}
