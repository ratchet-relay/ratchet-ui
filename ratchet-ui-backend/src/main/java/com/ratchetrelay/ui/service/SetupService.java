package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.SetupException;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.setup.Blocked;
import com.ratchetrelay.ui.model.setup.Environment;
import com.ratchetrelay.ui.model.setup.InstallState;
import com.ratchetrelay.ui.model.setup.MasterKeyStep;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.model.setup.SetupStatus;
import com.ratchetrelay.ui.model.setup.SetupStep;
import com.ratchetrelay.ui.model.setup.TokenCheck;
import java.util.Optional;

/**
 * The installation wizard. Steps run in this install's order ({@link SetupStatus}): with e-mail
 * verification required for local accounts, SMTP comes before the first account, else after
 * recovery. A step set by a property or environment variable (login methods or mail set that way)
 * is a preset, applied by itself and never changed here. Registration and recovery are different: a
 * property gives their default, so they are done and the wizard may still change them. The
 * operator's config file gives the public URL, the port, TLS, the database and the master key: the
 * wizard shows them ({@link #environment}), and the master key step binds the key once the
 * installer confirmed a copy is kept. The first account is claimed once ({@code
 * install.first_user_id}); from then on only its session reaches the wizard. Setup mode ends after
 * the unlock step ({@link #endSetupMode}); every user then signs in, and the first account alone
 * adds clusters, through the cluster routes, until its first proof of admin on {@code *} finishes
 * setup ({@link #clusterAdded}). State lives in the {@code install} table.
 */
public interface SetupService {

  /** What step 4 and the log say about losing the master key. */
  String MASTER_KEY_WARNING =
      "This key encrypts every secret Ratchet UI stores: login provider secrets, the mail"
          + " password, users' private keys and the keys of the certificate authorities"
          + " it runs. Ratchet UI cannot start without it, and nothing can recover it. If"
          + " it is lost, the installation is lost: every user must be set up again and"
          + " every cluster added again. Store a copy outside this server now (a password"
          + " manager or a secret store), and check it matches the key id shown here.";

  /**
   * Where setup stands.
   *
   * @param setupSession whether the caller's session holds the setup authority (the token step is
   *     then done; it is also done for everyone once the token opened a session anywhere)
   * @return the status
   */
  SetupStatus status(boolean setupSession);

  /**
   * The first account, once claimed.
   *
   * @return its user id, empty before
   */
  Optional<Long> firstUserId();

  /**
   * Whether a user is the first account while the first cluster waits (setup mode ended, no proof
   * of admin on {@code *} yet): it alone may add a cluster then ({@link
   * com.ratchetrelay.ui.security.Authorities#CLUSTER_STEP}).
   *
   * @param userId the user
   * @return true for the first account in state {@link InstallState#CLUSTER}
   */
  boolean addsFirstCluster(long userId);

  /**
   * Where the install stands: setup mode, the cluster step after it, or finished.
   *
   * @return the state
   */
  InstallState state();

  /**
   * Whether setup mode ended: every user then signs in and uses the app, while the first cluster
   * waits too.
   *
   * @return true when the state is not {@link InstallState#SETUP}
   */
  boolean setupModeEnded();

  /**
   * Checks a setup token; failures are counted per client.
   *
   * @param token what the installer typed
   * @param client the client address
   * @return the answer
   */
  TokenCheck checkToken(String token, String client);

  /**
   * The public URL, from the config file.
   *
   * @return the URL (always present once started)
   */
  Optional<PublicUrl> publicUrl();

  /**
   * Why the UI serves nothing but {@code GET /api/setup}: the database cannot be opened (retried
   * meanwhile), or the master key is not usable or not the one bound.
   *
   * @return why, empty when it serves
   */
  Optional<Blocked> blocked();

  /**
   * The master key step: the key's id, whether bound.
   *
   * @return the step
   */
  MasterKeyStep masterKey();

  /**
   * The master key step: the installer confirms a copy of the key is kept outside this server; the
   * key is then bound to this install (its check value stored), and another key blocks later
   * starts.
   *
   * @param keyStored must be true
   * @throws SetupException INVALID when not true, ALREADY_DONE
   */
  void confirmMasterKey(boolean keyStored);

  /**
   * What the operator's config file and environment give this app, shown read-only after the token:
   * the config file, the public URL, the port, the certificate served, the database, the master
   * key's id.
   *
   * @return the environment
   */
  Environment environment();

  /**
   * Checks that the wizard may do a step now: setup mode not ended, and every step before it in
   * this install's order done (the token step aside: the session decides it). A step stays open
   * after it is done, so the first account can go back to it until setup finishes.
   *
   * @param step {@link SetupStep#AUTHENTICATION}, {@link SetupStep#SMTP}, {@link
   *     SetupStep#FIRST_ACCOUNT}, {@link SetupStep#REGISTRATION} or {@link SetupStep#RECOVERY}
   * @throws SetupException OUT_OF_ORDER, or ALREADY_DONE once setup mode ended
   */
  void requireStepOpen(SetupStep step);

  /**
   * Checks that setup mode may end: not ended yet, and every step done (or preset).
   *
   * @throws SetupException OUT_OF_ORDER naming the first step not done, or ALREADY_DONE once setup
   *     mode ended
   */
  void requireStepsDone();

  /**
   * Ends setup mode once every step is done (or preset): the state goes to {@link
   * InstallState#CLUSTER}, the setup token is void, and the session that ended it keeps signing in
   * (it loses the setup authority at its next request). Audited ({@code setup.finish}).
   *
   * @param userId the caller, the first account
   * @throws SetupException OUT_OF_ORDER naming the first step not done, ALREADY_DONE once setup
   *     mode ended
   * @throws RefusedException STATE when the caller is not the first account
   */
  void endSetupMode(long userId);

  /**
   * Run in the transaction that stores a proof of admin on {@code *} for a cluster (adding one in
   * mode {@code uploaded}, or the enrollment that activates one in mode {@code issued}): while the
   * cluster step waits and the user is the first account, it marks setup finished and audits it
   * ({@code setup.first-cluster}); from the commit on the app serves everything. Otherwise it does
   * nothing.
   *
   * @param userId the user whose proof is stored
   * @param cluster the cluster
   */
  void clusterAdded(long userId, Cluster cluster);
}
