package com.ratchetrelay.ui.message;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.messaging.Message;
import com.ratchetrelay.client.messaging.MessageId;
import com.ratchetrelay.client.messaging.PublishResult;
import com.ratchetrelay.client.messaging.Session;
import com.ratchetrelay.client.messaging.TransactionId;
import java.util.UUID;

/** The {@link MessageGateway} over the SDK's {@code Session} and prepared transaction calls. */
public final class SdkMessageGateway implements MessageGateway {

    @Override
    public long maxMessageBytes(RatchetClient client) {
        return client.serverLimits().maxMessageBytes();
    }

    @Override
    public PublishedView publish(RatchetClient client, String topic, UUID id, byte[] value) {
        MessageId messageId = MessageId.of(id);
        PublishResult result;

        try (Session session = client.openSession()) {
            session.begin();
            result = session.publish(topic, Message.of(messageId, value));
            session.commit();
        }

        return new PublishedView(messageId.toString(), result.name());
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
