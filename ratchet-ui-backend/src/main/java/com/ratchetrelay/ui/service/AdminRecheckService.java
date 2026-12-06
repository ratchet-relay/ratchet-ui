package com.ratchetrelay.ui.service;

/**
 * Checks a user's proofs of admin on {@code *} again when a session unlocks (u3.md section 6): an
 * {@code ACL_LIST} as the user on each cluster they hold a key for, in parallel, waited for at most
 * 10 s in all. Each answer refreshes that proof (and the session's cached rights); a failed check
 * leaves the proof as it was.
 */
public interface AdminRecheckService {

    /**
     * Checks again; never throws for a cluster that fails.
     *
     * @param userId the user
     * @param sessionId the session, unlocked
     * @return how many clusters answered in time
     */
    int recheck(long userId, String sessionId);
}
