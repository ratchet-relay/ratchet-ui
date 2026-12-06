package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.event.UserSessionsEndedEvent;
import java.util.Optional;

/**
 * The data keys of unlocked sessions, in memory only (never in a session attribute, so never
 * serialized). Keyed by session id; each entry names its user. Entries go when the session ends
 * ({@link UnlockedKeysListener}), when it locks, and when every session of the user ends ({@link
 * UserSessionsEndedEvent}).
 */
public interface UnlockedKeys {

    /**
     * Unlocks a session.
     *
     * @param sessionId the session
     * @param userId its user
     * @param dataKey the data key; copied, so the caller zeroes its own
     */
    void put(String sessionId, long userId, byte[] dataKey);

    /**
     * A copy of a session's data key.
     *
     * @param sessionId the session
     * @param userId the user it must belong to
     * @return a copy the caller zeroes when done; empty when the session is locked or another
     *     user's
     */
    Optional<byte[]> dataKey(String sessionId, long userId);

    /**
     * Whether a session is unlocked for a user.
     *
     * @param sessionId the session
     * @param userId the user
     * @return true when unlocked
     */
    boolean isUnlocked(String sessionId, long userId);

    /**
     * Locks a session (its key is zeroed).
     *
     * @param sessionId the session
     */
    void drop(String sessionId);

    /**
     * Locks every session of a user but one.
     *
     * @param userId the user
     * @param keep a session to keep, or null
     */
    void dropUser(long userId, String keep);

    /**
     * How many sessions are unlocked (for tests and metrics).
     *
     * @return the count
     */
    int size();
}
