package com.ratchetrelay.ui.model.setup;

/** The wizard steps after the setup token (step 1), in order. U1 builds the first three. */
public enum SetupStep {

    /** Step 2: the public URL of the UI. */
    PUBLIC_URL(2),
    /** Step 3: the PostgreSQL database, from the environment; shown, never set here. */
    DATABASE(3),
    /** Step 4: the master key, from the environment; bound once a kept copy is confirmed. */
    MASTER_KEY(4),
    /** Step 5: the login methods. */
    LOGIN_METHODS(5),
    /** Step 6: open registration or approval, allowed e-mail domains. */
    REGISTRATION(6),
    /** Step 7: whether recovery offers to clear the admins. */
    RECOVERY(7),
    /** Step 8: mail (SMTP), on after a check code came back, or off. */
    SMTP(8),
    /** Step 9: the first account and its passkey. */
    FIRST_ACCOUNT(9),
    /** Step 10: the first cluster, with a proven admin certificate. */
    FIRST_CLUSTER(10);

    private final int number;

    SetupStep(int number) {
        this.number = number;
    }

    /**
     * The step number in the wizard.
     *
     * @return 2 to 10
     */
    public int number() {
        return number;
    }

    /**
     * Whether this step comes at or before another.
     *
     * @param other the other step
     * @return true when this step is not later
     */
    public boolean atOrBefore(SetupStep other) {
        return ordinal() <= other.ordinal();
    }
}
