package com.ratchetrelay.ui.topic;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.user.LockedException;
import java.util.List;
import java.util.Optional;

/**
 * Topics of a cluster, as the signed-in user. The server decides every call: the list shows only
 * the topics a rule gives the user {@code publish}, {@code consume} or {@code admin} on, and a
 * sample needs {@code consume}. Reads and samples are not audited (views).
 *
 * <p>Every method throws {@link RefusedException} for the refusals of {@code ClusterCalls} and
 * {@link LockedException} for a locked session.
 */
public interface Topics {

    /** The fewest bytes a sample may ask for. */
    int MIN_SAMPLE_BYTES = 1;

    /** The most bytes a sample may ask for (1 MiB). */
    int MAX_SAMPLE_BYTES = 1024 * 1024;

    /** The sample's budget when none is given (64 KiB). */
    int DEFAULT_SAMPLE_BYTES = 64 * 1024;

    /**
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param pattern an exact name or a prefix ending in {@code *}; null for every topic
     * @return the topics the user may see
     * @throws RefusedException INVALID for an empty pattern or one with {@code *} before its end
     */
    List<TopicView> list(long userId, String sessionId, long clusterId, String pattern);

    /**
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param name the topic's name
     * @return the topic
     * @throws RefusedException NOT_FOUND when there is none the user may see
     */
    TopicView get(long userId, String sessionId, long clusterId, String name);

    /**
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param name the topic's name
     * @param budgetBytes the most bytes of key, headers and value, {@value #MIN_SAMPLE_BYTES} to
     *     {@value #MAX_SAMPLE_BYTES}
     * @return one message, empty when the topic has none
     * @throws RefusedException INVALID for a budget out of range
     */
    Optional<SampleView> sample(
            long userId, String sessionId, long clusterId, String name, int budgetBytes);
}
