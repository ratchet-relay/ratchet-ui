package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.ClusterCalls;
import com.ratchetrelay.ui.config.ClusterWrites;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.RefusedException.Reason;
import com.ratchetrelay.ui.model.message.Published;
import com.ratchetrelay.ui.repository.MessageRepository;
import com.ratchetrelay.ui.service.MessageService;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** The {@link MessageService} over {@link ClusterCalls}, {@link ClusterWrites} and a gateway. */
public final class MessageServiceImpl implements MessageService {

    private static final Pattern TRANSACTION_ID = Pattern.compile("[0-9a-f]{24}");

    private static final Pattern UUID_TEXT =
            Pattern.compile(
                    "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    private final ClusterCalls calls;
    private final ClusterWrites writes;
    private final MessageRepository gateway;

    /**
     * @param calls calls to the clusters
     * @param writes audited writes to the clusters
     * @param gateway the messaging calls
     */
    public MessageServiceImpl(ClusterCalls calls, ClusterWrites writes, MessageRepository gateway) {
        this.calls = calls;
        this.writes = writes;
        this.gateway = gateway;
    }

    @Override
    public Published publish(
            long userId,
            String sessionId,
            long clusterId,
            String topic,
            String id,
            String value,
            String encoding) {
        if (topic == null || topic.isBlank()) {
            throw invalid("name the topic");
        }

        String how = encoding == null ? UTF8 : encoding;
        byte[] bytes = decode(value, how);
        UUID messageId = messageId(id);
        long max = calls.call(userId, sessionId, clusterId, gateway::maxMessageBytes);

        if (bytes.length > max) {
            throw new RefusedException(
                    Reason.INVALID,
                    "the value has " + bytes.length + " bytes; the cluster takes at most " + max,
                    Map.of("maxMessageBytes", max));
        }

        return writes.write(
                userId,
                sessionId,
                clusterId,
                "message.publish",
                topic,
                (client, details) -> {
                    details.put("message-id", messageId)
                            .put("value-bytes", bytes.length)
                            .put("encoding", how);
                    Published published = gateway.publish(client, topic, messageId, bytes);
                    details.put("result", published.result());
                    return published;
                });
    }

    @Override
    public void commit(long userId, String sessionId, long clusterId, String transactionId) {
        decide(userId, sessionId, clusterId, transactionId, true);
    }

    @Override
    public void rollback(long userId, String sessionId, long clusterId, String transactionId) {
        decide(userId, sessionId, clusterId, transactionId, false);
    }

    private void decide(
            long userId, String sessionId, long clusterId, String transactionId, boolean commit) {
        if (transactionId == null || !TRANSACTION_ID.matcher(transactionId).matches()) {
            throw invalid("a transaction id is 24 lowercase hexadecimal characters");
        }

        writes.write(
                userId,
                sessionId,
                clusterId,
                commit ? "transaction.commit" : "transaction.rollback",
                transactionId,
                (client, details) -> {
                    if (commit) {
                        gateway.commitPrepared(client, transactionId);
                    } else {
                        gateway.rollbackPrepared(client, transactionId);
                    }

                    return null;
                });
    }

    /** Never puts the value, or a part of it, into a message. */
    static byte[] decode(String value, String encoding) {
        if (value == null) {
            throw invalid("value is needed (it may be empty)");
        }

        return switch (encoding) {
            case UTF8 -> value.getBytes(StandardCharsets.UTF_8);
            case BASE64 -> {
                try {
                    yield Base64.getDecoder().decode(value);
                } catch (IllegalArgumentException e) {
                    throw invalid("the value is not valid base64");
                }
            }
            default -> throw invalid("encoding is utf8 or base64");
        };
    }

    static UUID messageId(String id) {
        if (id == null || id.isEmpty()) {
            return UUID.randomUUID();
        }

        if (!UUID_TEXT.matcher(id).matches()) {
            throw invalid("a message id is a UUID, such as 0f8fad5b-d9cb-469f-a165-70867728950e");
        }

        UUID uuid = UUID.fromString(id);

        if (uuid.getMostSignificantBits() == 0 && uuid.getLeastSignificantBits() == 0) {
            throw invalid("a message id must not be all zeros");
        }

        return uuid;
    }

    private static RefusedException invalid(String message) {
        return new RefusedException(Reason.INVALID, message);
    }
}
