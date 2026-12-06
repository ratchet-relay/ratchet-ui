package com.ratchetrelay.ui.model.audit;

import java.util.Locale;

/** How an audited action ended. */
public enum AuditOutcome {
    /** Done. */
    OK,
    /** Refused: not allowed, or limited. */
    DENIED,
    /** Tried and failed: wrong input, a wrong token or password, an error. */
    FAILED,
    /**
     * Accepted by a cluster, but its wait for the change ran out: the change may still finish
     * (u4.md section 5).
     */
    PENDING;

    /**
     * @return the stored form, lower case
     */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Reads the stored form.
     *
     * @param id the stored form
     * @return the outcome
     * @throws IllegalArgumentException when unknown
     */
    public static AuditOutcome fromId(String id) {
        for (AuditOutcome o : values()) {
            if (o.id().equals(id)) {
                return o;
            }
        }

        throw new IllegalArgumentException(
                "unknown outcome \"" + id + "\": ok, denied, failed or pending");
    }
}
