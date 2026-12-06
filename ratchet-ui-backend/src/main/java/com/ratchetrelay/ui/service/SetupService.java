package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.SetupException;
import com.ratchetrelay.ui.model.setup.DatabaseConfig;
import com.ratchetrelay.ui.model.setup.DatabaseProbe;
import com.ratchetrelay.ui.model.setup.MasterKeyChoice;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.model.setup.SetupStatus;
import com.ratchetrelay.ui.model.setup.SetupStep;
import com.ratchetrelay.ui.model.setup.TokenCheck;
import java.util.Optional;

/**
 * The installation wizard. Steps run in order; a step set by a property or environment variable is
 * a preset, applied by itself and never changed here. State lives in memory until the database
 * step, then in the bootstrap file and the {@code install} table.
 */
public interface SetupService {

    /**
     * Where setup stands.
     *
     * @return the status
     */
    SetupStatus status();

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
     * @throws SetupException when invalid, preset, or the database step is done (the URL is then
     *     fixed)
     */
    PublicUrl setPublicUrl(String url);

    /**
     * Tests a database for step 3; writes nothing.
     *
     * @param config the database
     * @return what the test found
     */
    DatabaseProbe testDatabase(DatabaseConfig config);

    /**
     * The SQLite database in the data directory.
     *
     * @return its config
     */
    DatabaseConfig sqliteInDataDirectory();

    /**
     * Step 3: opens the database, runs the migrations, writes the bootstrap file.
     *
     * @param config the database
     * @throws SetupException out of order, preset, done, or the database cannot be used
     */
    void setDatabase(DatabaseConfig config);

    /**
     * Step 4: puts the master key in use and stores its check value.
     *
     * @param choice where the key is
     * @throws SetupException out of order, preset, done, or no usable key
     */
    void setMasterKey(MasterKeyChoice choice);

    /**
     * Checks that the wizard may do step 5 to 10 now: setup not finished, the steps before done.
     * Steps 5 to 8 can be gone back to until step 9 made the first account; step 9 stays open (the
     * first user signs in again) until setup finishes; step 10 needs step 9 done (an account with a
     * way to unlock).
     *
     * @param step {@link SetupStep#LOGIN_METHODS}, {@link SetupStep#REGISTRATION}, {@link
     *     SetupStep#RECOVERY}, {@link SetupStep#SMTP}, {@link SetupStep#FIRST_ACCOUNT} or {@link
     *     SetupStep#FIRST_CLUSTER}
     * @throws SetupException OUT_OF_ORDER or ALREADY_DONE
     */
    void requireStepOpen(SetupStep step);

    /**
     * Step 10's end: marks setup finished, in the caller's transaction (the one that saves the
     * first cluster), and audits it. From the commit on the setup token is void and the app leaves
     * setup mode.
     *
     * @param userId the first user, proven admin on {@code *}
     * @param clusterId the first cluster
     * @throws SetupException ALREADY_DONE (the transaction then saves nothing)
     */
    void finishSetup(long userId, long clusterId);
}
