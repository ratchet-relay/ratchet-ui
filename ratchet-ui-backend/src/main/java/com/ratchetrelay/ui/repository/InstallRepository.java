package com.ratchetrelay.ui.repository;

import com.ratchetrelay.ui.model.setup.Install;
import java.time.Instant;
import java.util.Optional;

/** The {@code install} table: one row, id 1. */
public interface InstallRepository {

  /**
   * Reads the row.
   *
   * @return the row, empty only before the first start made it
   */
  Optional<Install> find();

  /**
   * Makes the row when there is none. Instances starting together may both try: one makes it.
   *
   * @param stepDone the step just done
   * @param createdAt now
   * @return the row (the existing one when there was one)
   */
  Install createIfMissing(String stepDone, Instant createdAt);

  /**
   * Stores the public URL (wizard step 2).
   *
   * @param publicUrl the URL
   */
  void publicUrl(String publicUrl);

  /**
   * Records a step done.
   *
   * @param stepDone the step
   */
  void stepDone(String stepDone);

  /**
   * Records the master key and its check value, with the step done.
   *
   * @param stepDone the step
   * @param masterKeyId the key id
   * @param keyCheck the sealed check value, base64
   */
  void masterKey(String stepDone, String masterKeyId, String keyCheck);

  /**
   * The setup token every instance prints: stores the one given only while none is stored, so the
   * first instance to start sets it for all and a restart keeps it. Kept as is, not hashed (the
   * owner's exception), until setup mode ends.
   *
   * @param candidate a new token's text, stored only when none is
   * @return the stored token's text
   */
  String setupToken(String candidate);

  /**
   * Records that the setup token opened a session; the first time only.
   *
   * @param at when
   */
  void setupStarted(Instant at);

  /**
   * Claims the first account: succeeds only while none is claimed, so one user wins across
   * instances. Runs in the transaction that makes the user.
   *
   * @param userId the user
   * @return false when another user holds the claim
   */
  boolean claimFirstUser(long userId);

  /**
   * Makes a user the first account while the cluster step waits (recovery's claim): only the first
   * account may add the cluster.
   *
   * @param userId the user
   * @return false when the state is not {@code CLUSTER}, or the user is the first account already
   */
  boolean moveFirstUser(long userId);

  /**
   * Ends setup mode: the state goes from {@code SETUP} to {@code CLUSTER}, so the cluster step runs
   * outside it, and the setup token is cleared.
   *
   * @return false when setup mode had ended already
   */
  boolean endSetupMode();

  /**
   * Marks setup finished: the state goes from {@code CLUSTER} to {@code DONE}. Runs in the
   * transaction that stores the first proof of admin on {@code *}.
   *
   * @return false when the state was not {@code CLUSTER} (finished already)
   */
  boolean finish();
}
