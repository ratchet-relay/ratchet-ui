package com.ratchetrelay.ui.topic;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.rights.ClusterCalls;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The {@link Topics} over {@link ClusterCalls} and a {@link TopicGateway}. */
public final class DefaultTopics implements Topics {

    private final ClusterCalls calls;
    private final TopicGateway gateway;

    /**
     * @param calls calls to the clusters
     * @param gateway the reads
     */
    public DefaultTopics(ClusterCalls calls, TopicGateway gateway) {
        this.calls = calls;
        this.gateway = gateway;
    }

    @Override
    public List<TopicView> list(long userId, String sessionId, long clusterId, String pattern) {
        if (pattern != null) {
            int star = pattern.indexOf('*');

            if (pattern.isEmpty() || (star >= 0 && star != pattern.length() - 1)) {
                throw new RefusedException(
                        RefusedException.Reason.INVALID,
                        "a pattern is an exact name, or a prefix that ends in *");
            }
        }

        return calls.call(userId, sessionId, clusterId, client -> gateway.topics(client, pattern));
    }

    @Override
    public TopicView get(long userId, String sessionId, long clusterId, String name) {
        return calls.call(userId, sessionId, clusterId, client -> gateway.topic(client, name))
                .orElseThrow(() ->
                        new RefusedException(
                                RefusedException.Reason.NOT_FOUND,
                                "the cluster has no such topic, or you may not see it",
                                Map.of("retryable", false)));
    }

    @Override
    public Optional<SampleView> sample(
            long userId, String sessionId, long clusterId, String name, int budgetBytes) {
        if (budgetBytes < MIN_SAMPLE_BYTES || budgetBytes > MAX_SAMPLE_BYTES) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID,
                    "budgetBytes must be from " + MIN_SAMPLE_BYTES + " to " + MAX_SAMPLE_BYTES);
        }

        return calls.call(
                userId, sessionId, clusterId, client -> gateway.sample(client, name, budgetBytes));
    }
}
