package com.ratchetrelay.ui.event;

import java.util.Objects;

/**
 * Published (a Spring application event, synchronously) when a session was just unlocked with a
 * passkey or the passphrase, at {@code POST /api/session/unlock} or at a passkey sign-in: the
 * user's proofs of admin on {@code *} are checked again before the answer goes out.
 */
public final class SessionUnlockedEvent {

    private final long userId;
    private final String sessionId;

    /**
     * @param userId the user
     * @param sessionId the session, unlocked
     */
    public SessionUnlockedEvent(long userId, String sessionId) {
        this.userId = userId;
        this.sessionId = Objects.requireNonNull(sessionId, "sessionId");
    }

    /**
     * @return the user
     */
    public long userId() {
        return userId;
    }

    /**
     * @return the session
     */
    public String sessionId() {
        return sessionId;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof SessionUnlockedEvent e
                && e.userId == userId
                && e.sessionId.equals(sessionId);
    }

    @Override
    public int hashCode() {
        return Long.hashCode(userId) * 31 + sessionId.hashCode();
    }

    @Override
    public String toString() {
        return "SessionUnlockedEvent{user " + userId + "}";
    }
}
