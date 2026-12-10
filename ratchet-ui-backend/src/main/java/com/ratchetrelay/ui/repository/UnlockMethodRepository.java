package com.ratchetrelay.ui.repository;

import com.ratchetrelay.ui.model.unlock.Passkey;
import com.ratchetrelay.ui.model.unlock.UnlockPassphrase;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The B unlock methods: passkeys, passphrases, and each user's WebAuthn user handle. */
public interface UnlockMethodRepository {

  /**
   * A user's WebAuthn user handle.
   *
   * @param userId the user
   * @return the handle (base64url), empty before the first passkey
   */
  Optional<String> passkeyHandle(long userId);

  /**
   * Sets a user's WebAuthn user handle (once, at the first passkey).
   *
   * @param userId the user
   * @param handle 32 random bytes, base64url
   */
  void setPasskeyHandle(long userId, String handle);

  /**
   * The user of a WebAuthn user handle.
   *
   * @param handle the handle, base64url
   * @return the user's id
   */
  Optional<Long> userByPasskeyHandle(String handle);

  /**
   * Stores a passkey.
   *
   * @param passkey the passkey (its id is ignored)
   * @return it with its id
   */
  Passkey addPasskey(Passkey passkey);

  /**
   * A passkey by id.
   *
   * @param id the id
   * @return the passkey
   */
  Optional<Passkey> passkey(long id);

  /**
   * A passkey by credential id.
   *
   * @param credentialId the credential id, base64url
   * @return the passkey
   */
  Optional<Passkey> passkeyByCredential(String credentialId);

  /**
   * A user's passkeys, oldest first, every state.
   *
   * @param userId the user
   * @return the passkeys
   */
  List<Passkey> passkeys(long userId);

  /**
   * Records a use: the new counter and when.
   *
   * @param credentialId the credential id, base64url
   * @param signCount the counter
   * @param at when
   */
  void passkeyUsed(String credentialId, long signCount, Instant at);

  /**
   * Ends a passkey's enrollment.
   *
   * @param id the passkey
   * @param wrappedKey the sealed, wrapped data key (base64), or null for a passkey without PRF
   * @return false when it was not pending
   */
  boolean makeReady(long id, String wrappedKey);

  /**
   * Changes the label of a user's passkey.
   *
   * @param id the passkey
   * @param userId its user
   * @param label the new label
   * @return false when the user has no such passkey
   */
  boolean relabelPasskey(long id, long userId, String label);

  /**
   * Deletes a user's passkey.
   *
   * @param id the passkey
   * @param userId its user
   * @return false when the user has no such passkey
   */
  boolean deletePasskey(long id, long userId);

  /**
   * Deletes passkeys whose enrollment was left half done.
   *
   * @param before made before this
   * @return how many
   */
  int deletePendingBefore(Instant before);

  /**
   * A user's passphrase.
   *
   * @param userId the user
   * @return the passphrase
   */
  Optional<UnlockPassphrase> passphrase(long userId);

  /**
   * Sets a user's passphrase, replacing the one there is.
   *
   * @param passphrase the passphrase
   */
  void savePassphrase(UnlockPassphrase passphrase);

  /**
   * Deletes a user's passphrase.
   *
   * @param userId the user
   * @return false when there was none
   */
  boolean deletePassphrase(long userId);

  /**
   * Whether a user has a method that unlocks: a ready passkey with a wrapped key, or a passphrase.
   *
   * @param userId the user
   * @return true when it has one
   */
  boolean hasUnlockMethod(long userId);

  /**
   * Whether any user has a method that unlocks.
   *
   * @return true when one has
   */
  boolean anyUnlockMethod();
}
