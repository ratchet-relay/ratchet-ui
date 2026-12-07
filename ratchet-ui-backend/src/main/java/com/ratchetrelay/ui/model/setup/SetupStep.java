package com.ratchetrelay.ui.model.setup;

import java.util.Locale;

/**
 * The wizard's steps. The order of the constants is the order with e-mail verification required;
 * without it, {@link #SMTP} comes after {@link #RECOVERY} ({@link SetupStatus} holds the order for
 * this install). Ids, not numbers, name the steps.
 */
public enum SetupStep {

    /** The setup token from the log opens a setup session. */
    TOKEN,
    /** The public URL of the UI. */
    PUBLIC_URL,
    /** The PostgreSQL database, from the environment; shown, never set here. */
    DATABASE,
    /** The master key, from the environment; bound once a kept copy is confirmed. */
    MASTER_KEY,
    /**
     * The login methods, the allowed e-mail domains, and whether local accounts need a confirmed
     * address.
     */
    AUTHENTICATION,
    /** Mail (SMTP), on after a check code came back, or off. */
    SMTP,
    /**
     * The first account: signed in through a method, or a local account (confirmed if required).
     */
    FIRST_ACCOUNT,
    /** Open registration or approval. */
    REGISTRATION,
    /** Whether recovery offers to clear the admins. */
    RECOVERY,
    /** The first account's passkey or passphrase. */
    UNLOCK,
    /** The first cluster, with a proven admin certificate. */
    CLUSTER;

    /**
     * @return the id in the REST API, such as {@code public-url}
     */
    public String id() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    /**
     * The step of an id.
     *
     * @param id such as {@code first-account}
     * @return the step
     * @throws IllegalArgumentException when unknown
     */
    public static SetupStep fromId(String id) {
        for (SetupStep s : values()) {
            if (s.id().equals(id)) {
                return s;
            }
        }

        throw new IllegalArgumentException("unknown setup step: " + id);
    }

    /**
     * Whether this step comes at or before another in the order of the constants.
     *
     * @param other the other step
     * @return true when this step is not later
     */
    public boolean atOrBefore(SetupStep other) {
        return ordinal() <= other.ordinal();
    }
}
