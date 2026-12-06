package com.ratchetrelay.ui.topic;

import com.ratchetrelay.client.RatchetClient;
import java.util.List;
import java.util.Optional;

/**
 * Topic reads through a client, as UI values. The SDK implementation is the only class that touches
 * the SDK's topic values; tests put a fake in its place.
 */
public interface TopicGateway {

    /**
     * The topics the caller may see (the server filters by right).
     *
     * @param client the client
     * @param pattern an exact name or a prefix ending in {@code *}; null for every topic
     * @return the topics
     */
    List<TopicView> topics(RatchetClient client, String pattern);

    /**
     * @param client the client
     * @param name the topic's name
     * @return the topic, empty when there is none the caller may see
     */
    Optional<TopicView> topic(RatchetClient client, String name);

    /**
     * Reads one committed message, moving no cursor.
     *
     * @param client the client
     * @param name the topic's name
     * @param budgetBytes the most bytes of key, headers and value to send
     * @return the message, empty when the topic has none
     */
    Optional<SampleView> sample(RatchetClient client, String name, int budgetBytes);
}
