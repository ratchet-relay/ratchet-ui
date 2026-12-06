package com.ratchetrelay.ui.model.audit;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What a cluster write puts in its audit row, collected while it runs: the details (never a message
 * value, a key or a secret) and whether the cluster's wait ran out. Used by one request's thread.
 */
public final class AuditDetails {

    private final Map<String, String> details = new LinkedHashMap<>();
    private boolean pending;

    /**
     * Adds a detail; a null value adds nothing.
     *
     * @param name the name, in kebab case
     * @param value the value, written as text
     * @return this
     */
    public AuditDetails put(String name, Object value) {
        if (value != null) {
            details.put(name, String.valueOf(value));
        }

        return this;
    }

    /**
     * The cluster accepted the change but its wait ran out: the row's outcome is {@code pending}.
     *
     * @return this
     */
    public AuditDetails pending() {
        this.pending = true;
        return this;
    }

    /**
     * @return whether the wait ran out
     */
    public boolean isPending() {
        return pending;
    }

    /**
     * @return the details so far, in order
     */
    public Map<String, String> asMap() {
        return Collections.unmodifiableMap(details);
    }

    @Override
    public String toString() {
        return "AuditDetails" + details + (pending ? " pending" : "");
    }
}
