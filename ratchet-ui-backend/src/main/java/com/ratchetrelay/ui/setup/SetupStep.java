package com.ratchetrelay.ui.setup;

/** The wizard steps after the setup token (step 1), in order. U1 builds the first three. */
public enum SetupStep {

    /** Step 2: the public URL of the UI. */
    PUBLIC_URL(2),
    /** Step 3: SQLite or PostgreSQL. */
    DATABASE(3),
    /** Step 4: where the master key comes from. */
    MASTER_KEY(4),
    /** Step 5: the login methods. */
    LOGIN_METHODS(5),
    /** Step 6: open registration or approval, allowed e-mail domains. */
    REGISTRATION(6),
    /** Step 7: whether recovery offers to clear the admins. */
    RECOVERY(7),
    /** Step 8: the first account and its passkey. */
    FIRST_ACCOUNT(8),
    /** Step 9: the first cluster, with a proven admin certificate. */
    FIRST_CLUSTER(9);

    private final int number;

    SetupStep(int number) {
        this.number = number;
    }

    /**
     * The step number in the wizard.
     *
     * @return 2 to 9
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
