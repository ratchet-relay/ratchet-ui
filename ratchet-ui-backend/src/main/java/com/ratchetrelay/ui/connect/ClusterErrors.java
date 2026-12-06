package com.ratchetrelay.ui.connect;

import com.ratchetrelay.client.cluster.NodeInfo;
import com.ratchetrelay.client.exception.ConnectionException;
import com.ratchetrelay.client.exception.CreatedButNotReadException;
import com.ratchetrelay.client.exception.ErrorCode;
import com.ratchetrelay.client.exception.ExtensionCommandException;
import com.ratchetrelay.client.exception.LeaderTransferFailedException;
import com.ratchetrelay.client.exception.ListChangedException;
import com.ratchetrelay.client.exception.NodeHoldsMemberListException;
import com.ratchetrelay.client.exception.RatchetException;
import com.ratchetrelay.client.exception.RejectedException;
import com.ratchetrelay.client.exception.ServerException;
import com.ratchetrelay.client.exception.StaleVersionException;
import com.ratchetrelay.client.exception.TlsException;
import com.ratchetrelay.client.exception.TransactionLostException;
import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.api.RefusedException.Reason;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Maps the SDK's exceptions to the UI's problems (u4.md section 2). Each problem has a fixed {@code
 * detail} per reason, never the SDK's message, which goes to the log at INFO with the cluster and
 * user only (it holds node addresses and topic names, never key material). Every problem of a
 * cluster call has {@code retryable}, and {@code code} when the server gave one.
 */
public final class ClusterErrors {

    private static final Logger LOG = LoggerFactory.getLogger(ClusterErrors.class);

    private static final String DENIED_TEXT =
            "the cluster refused this: your certificate has no right to it";
    private static final String NOT_FOUND_TEXT = "the cluster has no such thing";
    private static final String STALE_TEXT =
            "it changed since you read it: read it again and retry";
    private static final String CONFLICT_TEXT = "the cluster's state does not allow this";
    private static final String RETRY_TEXT =
            "the cluster is busy or between leaders: try again in a moment";
    private static final String INVALID_TEXT = "the cluster refused the request as not valid";
    private static final String SERVER_ERROR_TEXT = "the cluster failed to do this";

    private ClusterErrors() {}

    /**
     * The answer for an SDK exception.
     *
     * @param e the exception
     * @param clusterId the cluster, for the log
     * @param userId the user, for the log
     * @return the refusal to throw
     */
    public static RefusedException map(RatchetException e, long clusterId, long userId) {
        if (e instanceof TlsException || e instanceof ConnectionException) {
            RuntimeException mapped = ConnectErrors.map(e, clusterId, userId);
            RefusedException refused = (RefusedException) mapped;
            return refused.with("retryable", e.isRetryable());
        }

        LOG.info(
                "Cluster {} refused a call of user {}: {}: {}",
                clusterId,
                userId,
                e.getClass().getSimpleName(),
                e.getMessage());

        if (e instanceof ServerException s) {
            return server(s.errorCode(), s.isRetryable());
        }

        if (e instanceof StaleVersionException) {
            return refused(Reason.STALE_VERSION, STALE_TEXT, false, null);
        }

        if (e instanceof LeaderTransferFailedException f) {
            return refused(
                            Reason.RETRY,
                            "the leader transfer did not finish: another node won the election",
                            true,
                            null)
                    .with("group", f.group())
                    .with("leader", f.leader().map(NodeInfo::id).orElse(null));
        }

        if (e instanceof ListChangedException || e instanceof TransactionLostException) {
            return refused(Reason.RETRY, RETRY_TEXT, true, null);
        }

        if (e instanceof NodeHoldsMemberListException h) {
            return refused(
                            Reason.NODE_HOLDS_MEMBER_LIST,
                            "the node still holds the cluster's member list: remove another node"
                                    + " first",
                            false,
                            null)
                    .with("node", h.node().toString());
        }

        if (e instanceof CreatedButNotReadException c) {
            return refused(
                            Reason.GONE_AFTER_CREATE,
                            "the topic was created, but was gone again before it could be read",
                            false,
                            null)
                    .with("topicId", c.topicId());
        }

        if (e instanceof RejectedException r) {
            return refused(Reason.REJECTED, "an extension on the cluster refused it", false, null)
                    .with("extension", r.extension())
                    .with("extensionCode", r.code())
                    .with("extensionText", r.text());
        }

        if (e instanceof ExtensionCommandException x) {
            if (x.isRetryable()) {
                return refused(Reason.RETRY, RETRY_TEXT, true, null)
                        .with("extension", x.extension());
            }

            return refused(Reason.REJECTED, "an extension on the cluster refused it", false, null)
                    .with("extension", x.extension())
                    .with("extensionCode", x.code())
                    .with("extensionText", x.text());
        }

        return refused(Reason.SERVER_ERROR, SERVER_ERROR_TEXT, e.isRetryable(), null);
    }

    /**
     * The answer for the SDK's refusal of a request before it was sent (its own checks).
     *
     * @param e the exception
     * @param clusterId the cluster, for the log
     * @param userId the user, for the log
     * @return the refusal to throw
     */
    public static RefusedException invalid(
            IllegalArgumentException e, long clusterId, long userId) {
        LOG.info(
                "The client refused a request of user {} to cluster {}: {}",
                userId,
                clusterId,
                e.getMessage());
        return refused(Reason.INVALID, INVALID_TEXT, false, null);
    }

    /**
     * The answer for a server error code. Exhaustive with no {@code default}: a code the SDK adds
     * fails this build until it is placed.
     *
     * @param code the server's code
     * @param retryable what the SDK says
     * @return the refusal
     */
    static RefusedException server(ErrorCode code, boolean retryable) {
        String name = code.name();
        return switch (code) {
            case DENIED -> refused(Reason.DENIED, DENIED_TEXT, false, name);
            case UNKNOWN_TOPIC,
                    TOPIC_DELETED,
                    NOT_FOUND,
                    TXN_UNKNOWN,
                    NOT_MEMBER,
                    UNKNOWN_SUBSCRIPTION ->
                    refused(Reason.NOT_FOUND, NOT_FOUND_TEXT, false, name);
            case ACL_VERSION, TOPIC_VERSION ->
                    refused(Reason.STALE_VERSION, STALE_TEXT, false, name);
            case TOPIC_EXISTS,
                    GROUP_EXISTS,
                    MEMBER_EXISTS,
                    MEMBER_ID_CONFLICT,
                    CONFLICT,
                    TXN_COMMITTED,
                    TXN_ABORTED,
                    NOT_FORMING,
                    MIN_VOTERS_FLOOR,
                    MIN_VOTERS_ABOVE,
                    NOT_VOTER,
                    NO_CANDIDATE,
                    CONFIRM_REQUIRED,
                    CURSOR_BEHIND_RETENTION,
                    SELF_NOT_IN_LIST,
                    FOUND_MISMATCH ->
                    refused(Reason.CONFLICT, CONFLICT_TEXT, false, name);
            case NO_LEADER, BUSY, NOT_ACCEPTING, NOT_CAUGHT_UP, FORMING, TOO_MANY_CONNECTIONS ->
                    refused(Reason.RETRY, RETRY_TEXT, true, name);
            case MEMBER_IS_LEADER ->
                    refused(
                            Reason.RETRY,
                            "the node leads a data group: transfer that group's leader to another"
                                    + " node first",
                            true,
                            name);
            case BAD_REQUEST, LIMIT, MESSAGE_TOO_LARGE, TXN_TOO_LARGE, TXN_GROUPS, EXT_UNKNOWN_OP ->
                    refused(Reason.INVALID, INVALID_TEXT, false, name);
            case INTERNAL, EXT_MISSING, EXT_FAILED, UNKNOWN ->
                    refused(Reason.SERVER_ERROR, SERVER_ERROR_TEXT, retryable, name);
        };
    }

    private static RefusedException refused(
            Reason reason, String detail, boolean retryable, String code) {
        Map<String, Object> properties = new LinkedHashMap<>();

        if (code != null) {
            properties.put("code", code);
        }

        properties.put("retryable", retryable);
        return new RefusedException(reason, detail, properties);
    }
}
