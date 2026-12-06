package com.ratchetrelay.ui.topic;

import com.ratchetrelay.client.RatchetClient;
import java.util.List;
import java.util.Optional;

/**
 * Topic calls through a client, as UI values. The SDK implementation is the only class that touches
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

    /**
     * Creates a topic and reads it back.
     *
     * @param client the client
     * @param spec the topic
     * @return the new topic
     */
    TopicView create(RatchetClient client, TopicSpec spec);

    /**
     * Previews a settings change: nothing changes. Built from a fresh read of the topic.
     *
     * @param client the client
     * @param edit the change
     * @return what it would do
     * @throws com.ratchetrelay.client.exception.StaleVersionException when the settings' version is
     *     no longer the edit's
     */
    AlterImpactView previewAlter(RatchetClient client, TopicEdit edit);

    /**
     * Changes a topic's settings, every reduction confirmed (the caller guards them). Built from a
     * fresh read of the topic.
     *
     * @param client the client
     * @param edit the change
     * @return what it did
     * @throws com.ratchetrelay.client.exception.StaleVersionException when the settings' version is
     *     no longer the edit's
     */
    AlterImpactView alter(RatchetClient client, TopicEdit edit);

    /**
     * @param client the client
     * @param name the topic's name
     * @return what dropping it would remove; nothing changes
     */
    DropImpactView previewDrop(RatchetClient client, String name);

    /**
     * @param client the client
     * @param name the topic's name
     * @return what the drop removed
     */
    DropImpactView drop(RatchetClient client, String name);

    /**
     * Previews an extension change: nothing changes. Built from a fresh read of the topic.
     *
     * @param client the client
     * @param edit the change
     * @return what it would do
     * @throws com.ratchetrelay.client.exception.StaleVersionException when the extensions' version
     *     is no longer the edit's
     */
    ExtensionImpactView previewExtensions(RatchetClient client, ExtensionEdit edit);

    /**
     * Enables and disables extensions on a topic. Built from a fresh read of the topic.
     *
     * @param client the client
     * @param edit the change
     * @return what it did
     * @throws com.ratchetrelay.client.exception.StaleVersionException when the extensions' version
     *     is no longer the edit's
     */
    ExtensionImpactView changeExtensions(RatchetClient client, ExtensionEdit edit);
}
