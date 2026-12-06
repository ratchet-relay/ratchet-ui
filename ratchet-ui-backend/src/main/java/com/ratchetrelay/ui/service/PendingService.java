package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.model.pending.PendingActions;

/**
 * The pending indicator ({@code GET /api/pending}). Reads the database and memory only, never a
 * cluster, so the browser can poll it.
 */
public interface PendingService {

    /**
     * What waits on a signed-in user.
     *
     * @param userId the user
     * @param sessionId the session (its rights marks)
     * @param admin whether the user is a UI admin (then the registrations to approve count)
     * @return the pending actions
     */
    PendingActions pending(long userId, String sessionId, boolean admin);
}
