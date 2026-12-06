package com.ratchetrelay.ui.node;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.rights.ClusterCalls;
import java.util.List;
import java.util.Map;

/** The {@link ClusterNodes} over {@link ClusterCalls} and a {@link NodeGateway}. */
public final class DefaultClusterNodes implements ClusterNodes {

    private final ClusterCalls calls;
    private final NodeGateway gateway;

    /**
     * @param calls calls to the clusters
     * @param gateway the reads
     */
    public DefaultClusterNodes(ClusterCalls calls, NodeGateway gateway) {
        this.calls = calls;
        this.gateway = gateway;
    }

    @Override
    public List<NodeView> nodes(long userId, String sessionId, long clusterId) {
        return calls.call(userId, sessionId, clusterId, gateway::nodes);
    }

    @Override
    public ClusterHealthView health(long userId, String sessionId, long clusterId) {
        return calls.call(userId, sessionId, clusterId, gateway::health);
    }

    @Override
    public NodeHealthView nodeHealth(long userId, String sessionId, long clusterId, int nodeId) {
        return calls.call(
                userId,
                sessionId,
                clusterId,
                client -> {
                    for (NodeView n : gateway.nodes(client)) {
                        if (n.id() == nodeId) {
                            return gateway.nodeHealth(client, n.address());
                        }
                    }

                    throw new RefusedException(
                            RefusedException.Reason.NOT_FOUND,
                            "the cluster has no node " + nodeId,
                            Map.of("retryable", false));
                });
    }

    @Override
    public List<GroupView> groups(long userId, String sessionId, long clusterId) {
        return calls.call(userId, sessionId, clusterId, gateway::groups);
    }

    @Override
    public ClusterSettingsView settings(long userId, String sessionId, long clusterId) {
        return calls.call(userId, sessionId, clusterId, gateway::settings);
    }
}
