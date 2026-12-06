package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.message.Published;

/**
 * Publishing one message and deciding prepared transactions, as the signed-in user. The server
 * decides: publishing needs {@code publish} on the topic, commit and rollback {@code admin} on
 * {@code *}. Audited ({@code message.publish}, {@code transaction.commit}, {@code
 * transaction.rollback}); a message's value never goes into a log, an audit row or a problem.
 *
 * <p>Every method throws {@link RefusedException} for the refusals of {@code ClusterCalls} and
 * {@link LockedException} for a locked session.
 */
public interface MessageService {

    /** The value given as text, sent as its UTF-8 bytes. */
    String UTF8 = "utf8";

    /** The value given in base64, sent as the bytes it decodes to. */
    String BASE64 = "base64";

    /**
     * Publishes one message, in a transaction of its own.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param topic the topic
     * @param id the message's id (a UUID); null or empty for a new random one
     * @param value the value, as the encoding says
     * @param encoding {@value #UTF8} (the default when null) or {@value #BASE64}
     * @return the id and the server's answer: {@code PUBLISHED} ({@code DUPLICATE} only for an id
     *     the same transaction already holds, which one message never does). An id committed before
     *     is dropped at the commit without a word: a resend is safe, and stores nothing.
     * @throws RefusedException INVALID for an empty topic, a missing value, an unknown encoding, a
     *     value that is not base64, an id that is not a UUID or is all zeros, or a value larger
     *     than the server takes (nothing sent); REJECTED when an extension refused it
     */
    Published publish(
            long userId,
            String sessionId,
            long clusterId,
            String topic,
            String id,
            String value,
            String encoding);

    /**
     * Commits a prepared transaction.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param transactionId its id: 24 lowercase hexadecimal characters
     * @throws RefusedException INVALID for an id of another form; NOT_FOUND ({@code TXN_UNKNOWN});
     *     CONFLICT ({@code TXN_COMMITTED}, {@code TXN_ABORTED})
     */
    void commit(long userId, String sessionId, long clusterId, String transactionId);

    /**
     * Rolls back a prepared transaction.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param transactionId its id: 24 lowercase hexadecimal characters
     * @throws RefusedException as {@link #commit}
     */
    void rollback(long userId, String sessionId, long clusterId, String transactionId);
}
