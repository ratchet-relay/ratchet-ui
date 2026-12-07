package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.SetupException;
import com.ratchetrelay.ui.model.cluster.Cluster;
import com.ratchetrelay.ui.model.setup.DatabaseServer;
import com.ratchetrelay.ui.model.setup.MasterKeyInfo;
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
 * session reaches the wizard. State lives in the {@code install} table.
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
     * Whether setup finished (the app then serves everything).
     *
     * @return true when finished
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
     * Step 2.
     *
     * @param url the public URL
     * @return the URL in its normal form
     * @throws SetupException when invalid, preset, or step 4 is done (the URL is then fixed)
     */
    PublicUrl setPublicUrl(String url);

    /**
     * Step 3: the database the start opened.
     *
     * @return the server, database and user
     */
    DatabaseServer database();

    /**
     * Step 4: the master key the start loaded.
     *
     * @return its id, source, and whether it is bound
     */
    MasterKeyInfo masterKey();

    /**
     * Step 4: the installer confirms a copy of the master key is kept outside this server; the key
     * is then bound to this install (its check value stored), and a different key stops later
     * starts.
     *
     * @param keyStored must be true
     * @throws SetupException INVALID when not true, OUT_OF_ORDER before step 2, ALREADY_DONE
     */
    void confirmMasterKey(boolean keyStored);

    /**
     * Checks that the wizard may do a step now: setup not finished, and every step before it in
     * this install's order done (the token step aside: the session decides it). A step stays open
     * after it is done, so the first account can go back to it until setup finishes.
     *
     * @param step {@link SetupStep#AUTHENTICATION}, {@link SetupStep#SMTP}, {@link
     *     SetupStep#FIRST_ACCOUNT}, {@link SetupStep#REGISTRATION}, {@link SetupStep#RECOVERY} or
     *     {@link SetupStep#CLUSTER}
     * @throws SetupException OUT_OF_ORDER or ALREADY_DONE
     */
    void requireStepOpen(SetupStep step);

    /**
     * The cluster step's end: marks setup finished, in the caller's transaction (the one that saves
     * the first cluster), and audits it. From the commit on the setup token is void and the app
     * leaves setup mode.
     *
     * @param userId the first user, proven admin on {@code *}
     * @param clusterId the first cluster
     * @throws SetupException ALREADY_DONE (the transaction then saves nothing)
     */
    void finishSetup(long userId, long clusterId);

    /**
     * The cluster step in mode {@code issued}: the pending cluster the first account added, waiting
     * for its signed chain or for the first account's enrollment. Read from the database, so a
     * restart finds it. No one else can add a cluster before setup finishes, so there is at most
     * one.
     *
     * @return it; empty when none waits, or once setup finished
     */
    Optional<Cluster> pendingFirstCluster();
}
