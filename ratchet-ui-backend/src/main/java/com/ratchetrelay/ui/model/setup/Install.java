package com.ratchetrelay.ui.model.setup;

import java.time.Instant;
import java.util.Optional;

/** The one row of the {@code install} table. */
public final class Install {

    private final InstallState state;
    private final String stepDone;
    private final Instant createdAt;
    private final String masterKeyId;
    private final String keyCheck;

    /**
     * @param state the state
     * @param stepDone the last setup step done (a {@code SetupStep} name)
     * @param createdAt when the row was made
     * @param masterKeyId the id of the master key, null before step 4
     * @param keyCheck the sealed key check value (base64), null before step 4
     */
    public Install(
            InstallState state,
            String stepDone,
            Instant createdAt,
            String masterKeyId,
            String keyCheck) {
        this.state = state;
        this.stepDone = stepDone;
        this.createdAt = createdAt;
        this.masterKeyId = masterKeyId;
        this.keyCheck = keyCheck;
    }

    /**
     * @return the state
     */
    public InstallState state() {
        return state;
    }

    /**
     * @return the last setup step done
     */
    public String stepDone() {
        return stepDone;
    }

    /**
     * @return when the row was made
     */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * @return the master key id, empty before step 4
     */
    public Optional<String> masterKeyId() {
        return Optional.ofNullable(masterKeyId);
    }

    /**
     * @return the sealed key check value (base64), empty before step 4
     */
    public Optional<String> keyCheck() {
        return Optional.ofNullable(keyCheck);
    }

    @Override
    public String toString() {
        return "Install{state="
                + state
                + ", stepDone="
                + stepDone
                + ", createdAt="
                + createdAt
                + ", masterKeyId="
                + masterKeyId
                + "}";
    }
}
