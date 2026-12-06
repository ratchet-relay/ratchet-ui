package com.ratchetrelay.ui.event;

import java.util.Objects;
import java.util.Optional;

/**
 * Published (a Spring application event) when every session of a user ends at once, after the
 * change that ends them is committed: the user disabled, refused, or given a new password (a reset,
 * or an own change, which keeps the session that made it). What sessions hold in memory (unlocked
 * keys, U3b's clients) goes at once, not at the other sessions' next request, which may never come.
 */
public final class UserSessionsEndedEvent {

    private final long userId;
    private final String keepSessionId;

    /**
     * @param userId the user
     * @param keepSessionId a session that stays (an own password change), or null for none
     */
    public UserSessionsEndedEvent(long userId, String keepSessionId) {
        this.userId = userId;
        this.keepSessionId = keepSessionId;
    }

    /**
     * @return the user
     */
    public long userId() {
        return userId;
    }

    /**
     * @return the session that stays, if any
     */
    public Optional<String> keepSessionId() {
        return Optional.ofNullable(keepSessionId);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof UserSessionsEndedEvent e
                && e.userId == userId
                && Objects.equals(e.keepSessionId, keepSessionId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, keepSessionId);
    }

    @Override
    public String toString() {
        return "UserSessionsEndedEvent{user "
                + userId
                + (keepSessionId == null ? "" : ", one kept")
                + "}";
    }
}
