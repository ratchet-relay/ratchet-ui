package com.ratchetrelay.ui.config;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.audit.AuditDetails;

/**
 * Writes to a cluster for the cluster API: a {@link ClusterCalls} call that also records one audit
 * row (u4.md section 5) with the cluster, the principal of the user's certificate, and the outcome:
 * {@code ok}, {@code pending} (the work said the cluster's wait ran out), {@code denied} (the
 * server's {@code DENIED}) or {@code failed} (any other refusal, with its reason, and the server's
 * code in the details). Refusals before any call (no certificate, an expired one, a locked session)
 * are not recorded, nor are the checks a service makes before calling this.
 */
public interface ClusterWrites {

    /**
     * The work of a write.
     *
     * @param <T> what it gives
     */
    @FunctionalInterface
    interface Work<T> {

        /**
         * @param client the session's client
         * @param details the audit row's details, to add to as the work learns them
         * @return what the work gives
         */
        T run(RatchetClient client, AuditDetails details);
    }

    /**
     * Runs a write and records it.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param action the audit action, such as {@code topic.create}
     * @param target the audit target, such as the topic's name
     * @param work the write
     * @param <T> what it gives
     * @return what the work gave
     * @throws RefusedException the refusals of {@link ClusterCalls}
     * @throws LockedException when the session is locked
     */
    <T> T write(
            long userId,
            String sessionId,
            long clusterId,
            String action,
            String target,
            Work<T> work);
}
