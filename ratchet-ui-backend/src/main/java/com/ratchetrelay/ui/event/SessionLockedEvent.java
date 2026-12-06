package com.ratchetrelay.ui.event;

import java.util.Objects;

/**
 * Published (a Spring application event) when a session locks while signed in ({@code POST
 * /api/session/lock}): what it holds through its unlock (its clients) goes with the key.
 */
public final class SessionLockedEvent {

    private final String sessionId;

    /**
     * @param sessionId the session
     */
    public SessionLockedEvent(String sessionId) {
        this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
    }

    /**
     * @return the session
     */
    public String sessionId() {
        return sessionId;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof SessionLockedEvent e && e.sessionId.equals(sessionId);
    }

    @Override
    public int hashCode() {
        return sessionId.hashCode();
    }

    @Override
    public String toString() {
        return "SessionLockedEvent{}";
    }
}
