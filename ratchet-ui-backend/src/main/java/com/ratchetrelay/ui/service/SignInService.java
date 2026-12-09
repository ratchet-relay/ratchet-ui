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
   * A sign-in through OIDC or GitHub. A known identity signs in its user; a new one with a verified
   * e-mail that a user without a local account already holds verified is linked to that user (whose
   * state does not change); otherwise a user is made: active with open registration or in {@link
   * SignInMode#FIRST_ACCOUNT}, pending with approval. With allowed domains set, only a verified
   * e-mail in one of them signs in. In {@link SignInMode#RECOVERY} a new user is made active, a
   * disabled one signs in, and the user becomes the run's recovery account (made active).
   *
   * @param identity who the provider says signed in
   * @param mode the rules
   * @return the user, active or pending
   * @throws SignInRefusedException DOMAIN, EMAIL_NOT_VERIFIED, DISABLED, or SETUP (a second user
   *     during setup)
   * @throws com.ratchetrelay.ui.exception.RefusedException STATE (the recovery run has another
   *     recovery account)
   */
  AppUser external(ExternalIdentity identity, SignInMode mode);

  /**
   * Makes a local account and its user: active with open registration or in {@link
   * SignInMode#FIRST_ACCOUNT} or {@link SignInMode#RECOVERY} (then the run's recovery account),
   * pending with approval. The allowed domains do not apply. The account signs in with its address,
   * which it holds from now on, before the address is confirmed.
   *
   * @param email the address it signs in with, stored form ({@link
   *     com.ratchetrelay.ui.service.EmailAddressService#forNewAccount})
   * @param password the password; never kept, logged or audited
   * @param displayName the name shown, or null for the address
   * @param mode the rules
   * @return the user
   * @throws com.ratchetrelay.ui.exception.RefusedException INVALID (address or password rules),
   *     EMAIL_TAKEN (another account holds the address), STATE (the recovery run has another
   *     recovery account)
   * @throws SignInRefusedException SETUP (a second user during setup)
   */
  AppUser registerLocal(String email, String password, String displayName, SignInMode mode);

  /**
   * A local sign-in with the account's address, confirmed or not. An unknown address and a wrong
   * password get the same answer. Five failures a minute per address, and per client address, then
   * {@code LIMITED}. In {@link SignInMode#RECOVERY} a disabled user signs in too, and the user
   * becomes the run's recovery account (made active).
   *
   * @param email the address as typed
   * @param password the password; never kept, logged or audited
   * @param client the client address
   * @param mode the rules
   * @return the user, active or pending
   * @throws SignInRefusedException WRONG_CREDENTIALS, LIMITED, DISABLED or SETUP
   * @throws com.ratchetrelay.ui.exception.RefusedException STATE (the recovery run has another
   *     recovery account)
   */
  AppUser local(String email, String password, String client, SignInMode mode);

  /**
   * Signs in through a passkey already checked ({@link UnlockMethodService#signIn}): the user's
   * state decides. In {@link SignInMode#RECOVERY} a disabled user signs in too, and the user
   * becomes the run's recovery account (made active).
   *
   * @param userId the passkey's user
   * @param passkeyId the passkey
   * @param client the client address
   * @param mode the rules
   * @return the user, active or pending
   * @throws SignInRefusedException DISABLED or SETUP
   * @throws com.ratchetrelay.ui.exception.RefusedException STATE (the recovery run has another
   *     recovery account)
   */
  AppUser passkey(long userId, long passkeyId, String client, SignInMode mode);

  /**
   * Checks a signed-in user's current password before a change to the account (its e-mail address).
   * Wrong passwords count against the same limits as local sign-ins and are audited under the
   * action.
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
   * @throws com.ratchetrelay.ui.exception.RefusedException NO_LOCAL_ACCOUNT, or INVALID (rules, or
   *     the same password)
   */
  void changePassword(long userId, String currentPassword, String newPassword, String client);
}
