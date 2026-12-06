package com.ratchetrelay.ui.repository;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.ui.model.message.Published;
import java.util.UUID;

/**
 * Publishing and prepared transactions through a client. The SDK implementation is the only class
 * that touches the SDK's messaging types; tests put a fake in its place.
 */
public interface MessageRepository {

    /**
     * @param client the client
     * @return the largest message the server takes, in bytes
     */
    long maxMessageBytes(RatchetClient client);

    /**
     * Publishes one message in a transaction of its own and commits it, so the server's refusal
     * comes back (a send without a transaction is dropped silently when refused).
     *
     * @param client the client
     * @param topic the topic
     * @param id the message's id
     * @param value the value
     * @return the server's answer
     */
    Published publish(RatchetClient client, String topic, UUID id, byte[] value);

    /**
     * @param client the client
     * @param transactionId a prepared transaction's id, 24 lowercase hexadecimal characters
     */
    void commitPrepared(RatchetClient client, String transactionId);

    /**
     * @param client the client
     * @param transactionId a prepared transaction's id, 24 lowercase hexadecimal characters
     */
    void rollbackPrepared(RatchetClient client, String transactionId);
}
