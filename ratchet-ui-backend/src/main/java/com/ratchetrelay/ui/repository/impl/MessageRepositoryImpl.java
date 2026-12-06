package com.ratchetrelay.ui.repository.impl;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.messaging.Message;
import com.ratchetrelay.client.messaging.MessageId;
import com.ratchetrelay.client.messaging.PublishResult;
import com.ratchetrelay.client.messaging.Session;
import com.ratchetrelay.client.messaging.TransactionId;
import com.ratchetrelay.ui.model.message.Published;
import com.ratchetrelay.ui.repository.MessageRepository;
import java.util.UUID;

/** The {@link MessageRepository} over the SDK's {@code Session} and prepared transaction calls. */
public final class MessageRepositoryImpl implements MessageRepository {

    @Override
    public long maxMessageBytes(RatchetClient client) {
        return client.serverLimits().maxMessageBytes();
    }

    @Override
    public Published publish(RatchetClient client, String topic, UUID id, byte[] value) {
        MessageId messageId = MessageId.of(id);
        PublishResult result;

        try (Session session = client.openSession()) {
            session.begin();
            result = session.publish(topic, Message.of(messageId, value));
            session.commit();
        }

        return new Published(messageId.toString(), result.name());
    }

    @Override
    public void commitPrepared(RatchetClient client, String transactionId) {
        client.commitPrepared(TransactionId.parse(transactionId));
    }

    @Override
    public void rollbackPrepared(RatchetClient client, String transactionId) {
        client.rollbackPrepared(TransactionId.parse(transactionId));
    }
}
