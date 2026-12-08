package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.SetupException;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.setup.Blocked;
import com.ratchetrelay.ui.model.setup.ConfigFileState;
import com.ratchetrelay.ui.model.setup.DatabaseStep;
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
 * recovery. A step set by a property or environment variable (the public URL, login methods or mail
 * set that way) is a preset, applied by itself and never changed here. Registration and recovery
 * are different: a property gives their default, so they are done and the wizard may still change
 * them. The database and the master key come from the environment and are there from the start:
 * their steps show them, and the master key step binds the key once the installer confirmed a copy
 * is kept. The first account is claimed once ({@code install.first_user_id}); from then on only its
 * session reaches the wizard. Setup mode ends after the unlock step ({@link #endSetupMode}); the
 * cluster step then runs outside it, through the cluster routes, until the first account's first
 * proof of admin on {@code *} finishes setup ({@link #clusterAdded}). State lives in the {@code
 * install} table.
 */
public interface SetupService {

  /** Why a sign-in or registration is refused while the cluster step waits. */
  String CLUSTER_STEP_SIGN_IN =
      "setup is not finished: only the first account signs in until it adds the first" + " cluster";

  /** Why a request is refused while the cluster step waits (503, reason {@code clusterStep}). */
  String CLUSTER_STEP_REFUSED = "setup is not finished: the first account adds the first cluster";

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
   * Where the install stands: setup mode, the cluster step after it, or finished.
   *
   * @return the state
   */
  InstallState state();

  /**
   * Whether setup finished (the app then serves everything).
   *
   * @return true when the state is {@link InstallState#DONE}
   */
  boolean isDone();

  /**
   * Checks a setup token; failures are counted per client.
   *
   * @param token what the installer typed
   * @param client the client address
   * @return the answer
   */
  TokenCheck checkToken(String token, String client);

  /**
   * The public URL, once known.
   *
   * @return the URL
   */
  Optional<PublicUrl> publicUrl();

  /**
   * The public URL step: open once the master key is bound, until the first account exists (the
   * login methods' redirect URIs are built from it).
   *
   * @param url the public URL
   * @return the URL in its normal form
   * @throws SetupException INVALID, PRESET, OUT_OF_ORDER before the master key, ALREADY_DONE once
   *     the first account exists
   */
  PublicUrl setPublicUrl(String url);

  /**
   * Why the UI serves nothing but {@code GET /api/setup}: the database in force at start cannot be
   * opened (retried meanwhile), or the bound master key is missing, invalid or another.
   *
   * @return why, empty when it serves
   */
  Optional<Blocked> blocked();

  /**
   * Whether the database is open.
   *
   * @return true once open
   */
  boolean isDatabaseOpen();

  /**
   * The database step: the variables, and the database once open.
   *
   * @return the step
   */
  DatabaseStep database();

  /**
   * The database step: reads the named variables, opens the database (migrations included), and
   * names them in the config file.
   *
   * @param urlVariable the variable holding the JDBC URL
   * @param usernameVariable the variable holding the user
   * @param passwordVariable the variable holding the password (or {@code file:/path})
   * @return the step
   * @throws SetupException INVALID_NAME, NOT_SET (the detail names which), INVALID (the URL),
   *     ALREADY_DONE once open
   * @throws com.ratchetrelay.ui.exception.DatabaseOpenException when it cannot be opened
   */
  DatabaseStep setDatabase(String urlVariable, String usernameVariable, String passwordVariable);

  /**
   * The master key step: the variable, the key once loaded, whether bound.
   *
   * @return the step
   */
  MasterKeyStep masterKey();

  /**
   * The master key step: reads the named variable and loads the key from it.
   *
   * @param variable the variable holding the key (or {@code file:/path})
   * @return the step
   * @throws SetupException INVALID_NAME, NOT_SET, INVALID_KEY, OUT_OF_ORDER before the database,
   *     ALREADY_DONE once bound
   */
  MasterKeyStep useMasterKey(String variable);

  /**
   * The master key step: the installer confirms a copy of the key is kept outside this server; the
   * key is then bound to this install (its check value stored), the config file names its variable,
   * and another key blocks later starts.
   *
   * @param keyStored must be true
   * @throws SetupException INVALID when not true, OUT_OF_ORDER with no key loaded, ALREADY_DONE
   */
  void confirmMasterKey(boolean keyStored);

  /**
   * The config file: where, whether written, its text.
   *
   * @return the file
   */
  ConfigFileState configFile();

  /**
   * Checks that the wizard may do a step now: setup mode not ended, and every step before it in
   * this install's order done (the token step aside: the session decides it). A step stays open
   * after it is done, so the first account can go back to it until setup finishes.
   *
   * @param step {@link SetupStep#AUTHENTICATION}, {@link SetupStep#SMTP}, {@link
   *     SetupStep#FIRST_ACCOUNT}, {@link SetupStep#REGISTRATION}, {@link SetupStep#RECOVERY} or
   *     {@link SetupStep#CLUSTER}
   * @throws SetupException OUT_OF_ORDER, or ALREADY_DONE once setup mode ended
   */
  void requireStepOpen(SetupStep step);

  /**
   * Ends setup mode once every step before the cluster step is done (or preset): the state goes to
   * {@link InstallState#CLUSTER}, the setup token is void, and the session that ended it keeps
   * signing in (it loses the setup authority at its next request). Audited ({@code setup.finish}).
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
