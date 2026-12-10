package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.config.UnlockedKeys;
import com.ratchetrelay.ui.event.SessionLockedEvent;
import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.SignInRefusedException;
import com.ratchetrelay.ui.model.unlock.Passkey;
import com.ratchetrelay.ui.model.unlock.UnlockState;
import com.ratchetrelay.ui.security.PasskeyCeremony;
import java.time.Instant;
import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * The B unlock: a user's passkeys (WebAuthn with PRF) and passphrase, each wrapping the user's data
 * key; unlocking a session (its data key in {@link UnlockedKeys}); and passkey sign-in. Every
 * failure here is audited; no PRF output, passphrase or key reaches a log, an exception or the
 * audit log.
 */
public interface UnlockMethodService {

  /**
   * Whether a session is unlocked, and what its user has.
   *
   * @param userId the user
   * @param sessionId the session
   * @return the state
   */
  UnlockState state(long userId, String sessionId);

  /**
   * A user's enrolled passkeys (ready), oldest first.
   *
   * @param userId the user
   * @return the passkeys
   */
  List<Passkey> passkeys(long userId);

  /**
   * Starts enrolling a passkey.
   *
   * @param userId the user
   * @param sessionId the session; unlocked when the user already has a method that unlocks
   * @param label the label, 1 to 100 characters
   * @return the creation ceremony
   * @throws LockedException when the user has a method that unlocks and the session is locked
   */
  PasskeyCeremony enrollOptions(long userId, String sessionId, String label);

  /**
   * Checks the new passkey and stores it pending; next, its PRF ceremony.
   *
   * @param userId the user
   * @param creation the creation ceremony
   * @param credential what {@code create()} gave
   * @return the PRF ceremony for the new passkey
   */
  PasskeyCeremony register(long userId, PasskeyCeremony creation, JsonNode credential);

  /**
   * Ends an enrollment: the PRF output wraps the data key (made when the user has no method yet)
   * and the session is unlocked; without one, the passkey only signs in.
   *
   * @param userId the user
   * @param sessionId the session
   * @param request the PRF ceremony
   * @param credential what {@code get()} gave
   * @param prf the PRF output (32 bytes), or null when the authenticator has no PRF; zeroed after
   * @param client the client address
   * @return the passkey, ready
   */
  Passkey finishEnrollment(
      long userId,
      String sessionId,
      PasskeyCeremony request,
      JsonNode credential,
      byte[] prf,
      String client);

  /**
   * Renames a passkey: its label only, so no unlock is needed.
   *
   * @param userId the user
   * @param id the passkey
   * @param label the new label, 1 to 100 characters once stripped
   * @return the passkey
   * @throws com.ratchetrelay.ui.exception.RefusedException INVALID for the label, NOT_FOUND when
   *     the user has no such passkey
   */
  Passkey renamePasskey(long userId, long id, String label);

  /**
   * Deletes a passkey.
   *
   * @param userId the user
   * @param id the passkey
   */
  void deletePasskey(long userId, long id);

  /**
   * Sets or replaces the passphrase.
   *
   * @param userId the user
   * @param sessionId the session; unlocked when the user already has a method that unlocks
   * @param passphrase the passphrase; zeroed after
   * @param client the client address
   */
  void setPassphrase(long userId, String sessionId, char[] passphrase, String client);

  /**
   * Deletes the passphrase.
   *
   * @param userId the user
   */
  void deletePassphrase(long userId);

  /**
   * Starts an unlock with a passkey.
   *
   * @param userId the user
   * @return the ceremony (the user's passkeys that unlock)
   */
  PasskeyCeremony unlockOptions(long userId);

  /**
   * Unlocks a session with a passkey.
   *
   * @param userId the user
   * @param sessionId the session
   * @param request the unlock ceremony
   * @param credential what {@code get()} gave
   * @param prf the PRF output; zeroed after
   * @param client the client address
   */
  void unlockWithPasskey(
      long userId,
      String sessionId,
      PasskeyCeremony request,
      JsonNode credential,
      byte[] prf,
      String client);

  /**
   * Unlocks a session with the passphrase.
   *
   * @param userId the user
   * @param sessionId the session
   * @param passphrase the passphrase; zeroed after
   * @param client the client address
   */
  void unlockWithPassphrase(long userId, String sessionId, char[] passphrase, String client);

  /**
   * Locks a session; publishes {@link SessionLockedEvent}, which closes its clients.
   *
   * @param userId the user
   * @param sessionId the session
   */
  void lock(long userId, String sessionId);

  /**
   * Checks that a session is unlocked.
   *
   * @param userId the user
   * @param sessionId the session
   * @throws com.ratchetrelay.ui.exception.RefusedException NO_UNLOCK_METHOD when the user has no
   *     method that unlocks
   * @throws LockedException when the session is locked
   */
  void requireUnlocked(long userId, String sessionId);

  /**
   * Starts a passkey sign-in.
   *
   * @return the ceremony (any discoverable passkey)
   */
  PasskeyCeremony signInOptions();

  /**
   * Checks a passkey sign-in.
   *
   * @param request the sign-in ceremony
   * @param credential what {@code get()} gave
   * @param client the client address
   * @return the passkey, ready
   * @throws SignInRefusedException {@code WRONG_CREDENTIALS} when it does not check out, {@code
   *     LIMITED}
   */
  Passkey signIn(PasskeyCeremony request, JsonNode credential, String client);

  /**
   * Unlocks the session a passkey sign-in just made, when the passkey unlocks. A wrong PRF output
   * leaves it locked (audited), the sign-in stands.
   *
   * @param passkey the passkey signed in with
   * @param sessionId the new session
   * @param prf the PRF output; zeroed after
   * @param client the client address
   * @return true when unlocked
   */
  boolean unlockAtSignIn(Passkey passkey, String sessionId, byte[] prf, String client);

  /**
   * Deletes passkeys whose enrollment was left half done.
   *
   * @param before made before this
   * @return how many
   */
  int deletePendingPasskeys(Instant before);
}
