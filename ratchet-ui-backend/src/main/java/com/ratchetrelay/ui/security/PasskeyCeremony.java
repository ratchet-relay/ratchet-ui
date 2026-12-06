package com.ratchetrelay.ui.security;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;
import java.util.Optional;

/**
 * A WebAuthn ceremony started by the server and waiting in the session for the browser's answer:
 * the options as JSON for the browser, and as Spring's object to check the answer against (its
 * challenge). Used once.
 */
public final class PasskeyCeremony implements Serializable {

    @Serial private static final long serialVersionUID = 1L;

    /** What a ceremony is for; each has its own place in the session. */
    public enum Kind {
        /** Registering a new passkey ({@code create()}). */
        CREATE,
        /** The PRF ceremony that ends an enrollment ({@code get()} on the new passkey). */
        ENROLL_PRF,
        /** Unlocking a signed-in session. */
        UNLOCK,
        /** Signing in. */
        SIGN_IN
    }

    private final Kind kind;
    private final String json;
    private final Serializable options;
    private final String label;
    private final Long passkeyId;

    /**
     * @param kind what it is for
     * @param json the options for the browser ({@code publicKey})
     * @param options Spring's options object
     * @param label the label of a passkey being created, or null
     * @param passkeyId the passkey of an enrollment's PRF ceremony, or null
     */
    public PasskeyCeremony(
            Kind kind, String json, Serializable options, String label, Long passkeyId) {
        this.kind = Objects.requireNonNull(kind, "kind");
        this.json = Objects.requireNonNull(json, "json");
        this.options = Objects.requireNonNull(options, "options");
        this.label = label;
        this.passkeyId = passkeyId;
    }

    /**
     * @return what it is for
     */
    public Kind kind() {
        return kind;
    }

    /**
     * @return the options for the browser, JSON
     */
    public String json() {
        return json;
    }

    /**
     * @return Spring's options object
     */
    public Serializable options() {
        return options;
    }

    /**
     * @return the label of a passkey being created
     */
    public Optional<String> label() {
        return Optional.ofNullable(label);
    }

    /**
     * @return the passkey of an enrollment's PRF ceremony
     */
    public Optional<Long> passkeyId() {
        return Optional.ofNullable(passkeyId);
    }

    /**
     * @return the session attribute it waits in
     */
    public String attribute() {
        return attribute(kind);
    }

    /**
     * The session attribute a ceremony of a kind waits in.
     *
     * @param kind the kind
     * @return the attribute name
     */
    public static String attribute(Kind kind) {
        return PasskeyCeremony.class.getName() + "." + kind.name();
    }

    @Override
    public String toString() {
        return "PasskeyCeremony{" + kind + "}";
    }
}
