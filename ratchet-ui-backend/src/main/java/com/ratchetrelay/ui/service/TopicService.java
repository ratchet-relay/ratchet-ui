package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.topic.AlterImpactReport;
import com.ratchetrelay.ui.model.topic.DropImpactReport;
import com.ratchetrelay.ui.model.topic.ExtensionEdit;
import com.ratchetrelay.ui.model.topic.ExtensionImpactReport;
import com.ratchetrelay.ui.model.topic.Topic;
import com.ratchetrelay.ui.model.topic.TopicEdit;
import com.ratchetrelay.ui.model.topic.TopicSample;
import com.ratchetrelay.ui.model.topic.TopicSpec;
import java.util.List;
import java.util.Optional;

/**
 * Topics of a cluster, as the signed-in user. The server decides every call: the list shows only
 * the topics a rule gives the user {@code publish}, {@code consume} or {@code admin} on, a sample
 * needs {@code consume}, and the writes {@code admin} on the topic's name. Reads, samples and dry
 * runs are not audited (views); writes are ({@code topic.create}, {@code topic.alter}, {@code
 * topic.drop}, {@code topic.extensions}).
 *
 * <p>Every method throws {@link RefusedException} for the refusals of {@code ClusterCalls} and
 * {@link LockedException} for a locked session.
 */
public interface TopicService {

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
    List<Topic> list(long userId, String sessionId, long clusterId, String pattern);

    /**
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param name the topic's name
     * @return the topic
     * @throws RefusedException NOT_FOUND when there is none the user may see
     */
    Topic get(long userId, String sessionId, long clusterId, String name);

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
    Optional<TopicSample> sample(
            long userId, String sessionId, long clusterId, String name, int budgetBytes);

    /**
     * Creates a topic.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param spec the topic
     * @return the new topic
     * @throws RefusedException INVALID for an empty name, a size or count below 1, a retention not
     *     positive, both a group and a group to create, or an extension named twice or blank
     */
    Topic create(long userId, String sessionId, long clusterId, TopicSpec spec);

    /**
     * Changes a topic's settings, or previews the change. The version is checked against a read
     * first (409 {@code stale-version}, nothing sent). Then the change is previewed: a dry run
     * answers the preview; a change with reductions not confirmed answers 409 {@code
     * confirm-reduction} with the preview ({@code impact}) and changes nothing (the SDK confirms
     * every reduction, so this is the guard).
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param edit the change
     * @param dryRun true to preview only
     * @return what it did, or would do
     * @throws RefusedException INVALID for a change of nothing, a size below 1 or a retention not
     *     positive; NOT_FOUND; STALE_VERSION; CONFIRM_REDUCTION
     */
    AlterImpactReport alter(
            long userId, String sessionId, long clusterId, TopicEdit edit, boolean dryRun);

    /**
     * Drops a topic, or previews the drop. A drop must name the topic again ({@code confirm}); a
     * dry run need not. The protocol has no version for a drop.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param name the topic's name
     * @param confirm the topic's name again; null for a dry run
     * @param dryRun true to preview only
     * @return what it removed, or would remove
     * @throws RefusedException INVALID when a drop's confirm is missing or another name
     */
    DropImpactReport drop(
            long userId,
            String sessionId,
            long clusterId,
            String name,
            String confirm,
            boolean dryRun);

    /**
     * Enables and disables extensions on a topic, or previews it. The version is checked against a
     * read first (409 {@code stale-version}, nothing sent).
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param edit the change
     * @param dryRun true to preview only
     * @return what it did, or would do
     * @throws RefusedException INVALID for no extension, a blank one, or one named twice;
     *     NOT_FOUND; STALE_VERSION
     */
    ExtensionImpactReport changeExtensions(
            long userId, String sessionId, long clusterId, ExtensionEdit edit, boolean dryRun);
}
