package com.ratchetrelay.ui.node;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.exception.ChangePendingException;
import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.api.RefusedException.Reason;
import com.ratchetrelay.ui.cluster.AddressMapping;
import com.ratchetrelay.ui.cluster.Cluster;
import com.ratchetrelay.ui.rights.ClusterCalls;
import com.ratchetrelay.ui.rights.ClusterWrites;
import com.ratchetrelay.ui.store.ClusterRepository;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The {@link ClusterNodes} over {@link ClusterCalls}, {@link ClusterWrites} and a {@link
 * NodeGateway}.
 */
public final class DefaultClusterNodes implements ClusterNodes {

    /** An address: a host (an IPv6 one in brackets) and a port. */
    private static final Pattern ADDRESS =
            Pattern.compile("(\\[[0-9A-Fa-f:.]+]|[^\\s:\\[\\]/]+):([0-9]{1,5})");

    private static final String MEMBER = "MEMBER";
    private static final String VOTER = "VOTER";

    private final ClusterCalls calls;
    private final ClusterWrites writes;
    private final NodeGateway gateway;
    private final ClusterRepository clusters;
    private final Duration wait;

    /**
     * @param calls calls to the clusters
     * @param writes audited writes to the clusters
     * @param gateway the node calls
     * @param clusters the cluster entries, for their seeds
     * @param wait how long a change waits for the cluster
     */
    public DefaultClusterNodes(
            ClusterCalls calls,
            ClusterWrites writes,
            NodeGateway gateway,
            ClusterRepository clusters,
            Duration wait) {
        this.calls = calls;
        this.writes = writes;
        this.gateway = gateway;
        this.clusters = clusters;
        this.wait = wait;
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
                client -> gateway.nodeHealth(client, node(client, nodeId).address()));
    }

    @Override
    public List<GroupView> groups(long userId, String sessionId, long clusterId) {
        return calls.call(userId, sessionId, clusterId, gateway::groups);
    }

    @Override
    public ClusterSettingsView settings(long userId, String sessionId, long clusterId) {
        return calls.call(userId, sessionId, clusterId, gateway::settings);
    }

    @Override
    public ChangeOutcome<NodeView> add(
            long userId,
            String sessionId,
            long clusterId,
            String address,
            boolean readOnly,
            String waitFor) {
        if (address == null || !ADDRESS.matcher(address).matches() || !port(address)) {
            throw invalid("an address is host:port, such as n4.example:7443 or [::1]:7443");
        }

        String until = waitFor == null ? MEMBER : waitFor.toUpperCase(Locale.ROOT);

        if (!until.equals(MEMBER) && !until.equals(VOTER)) {
            throw invalid("waitFor is MEMBER or VOTER");
        }

        if (readOnly && until.equals(VOTER)) {
            throw invalid("a read-only node never votes: wait for MEMBER");
        }

        return writes.write(
                userId,
                sessionId,
                clusterId,
                "node.add",
                address,
                (client, details) -> {
                    details.put("read-only", readOnly).put("wait-for", until);

                    try {
                        NodeView n =
                                gateway.add(client, address, readOnly, until.equals(VOTER), wait);
                        details.put("node-id", n.id());
                        return ChangeOutcome.done(n);
                    } catch (ChangePendingException e) {
                        details.pending();
                        return ChangeOutcome.pending();
                    }
                });
    }

    @Override
    public ChangeOutcome<NodeView> promote(
            long userId, String sessionId, long clusterId, int nodeId) {
        NodeView node = calls.call(userId, sessionId, clusterId, client -> node(client, nodeId));
        return writes.write(
                userId,
                sessionId,
                clusterId,
                "node.promote",
                node.address(),
                (client, details) -> {
                    details.put("node-id", nodeId);

                    try {
                        return ChangeOutcome.done(gateway.promote(client, node.address(), wait));
                    } catch (ChangePendingException e) {
                        details.pending();
                        return ChangeOutcome.pending();
                    }
                });
    }

    @Override
    public ChangeOutcome<NodeView> remove(
            long userId, String sessionId, long clusterId, int nodeId) {
        NodeView node = calls.call(userId, sessionId, clusterId, client -> node(client, nodeId));
        return writes.write(
                userId,
                sessionId,
                clusterId,
                "node.remove",
                node.address(),
                (client, details) -> {
                    details.put("node-id", nodeId);

                    try {
                        gateway.remove(client, node.address(), wait);
                        return ChangeOutcome.done(node);
                    } catch (ChangePendingException e) {
                        details.pending();
                        return ChangeOutcome.pending();
                    }
                });
    }

    @Override
    public ChangeOutcome<Integer> transferLeader(
            long userId, String sessionId, long clusterId, String group, Integer toNodeId) {
        if (group == null || group.isBlank()) {
            throw invalid("name the data group");
        }

        String to =
                toNodeId == null
                        ? null
                        : calls.call(
                                userId,
                                sessionId,
                                clusterId,
                                client -> node(client, toNodeId).address());
        return writes.write(
                userId,
                sessionId,
                clusterId,
                "group.transfer-leader",
                group,
                (client, details) -> {
                    details.put("to", toNodeId);

                    try {
                        NodeView leader = gateway.transferLeader(client, group, to, wait);
                        details.put("leader", leader.id());
                        return ChangeOutcome.done(leader.id());
                    } catch (ChangePendingException e) {
                        details.pending();
                        return ChangeOutcome.pending();
                    }
                });
    }

    @Override
    public ChangeOutcome<Boolean> setSetting(
            long userId, String sessionId, long clusterId, String name, long value) {
        ClusterSetting setting =
                ClusterSetting.fromId(name)
                        .orElseThrow(() ->
                                new RefusedException(
                                        Reason.NOT_FOUND,
                                        "no such setting: max-frame-bytes, max-inflight-appends,"
                                                + " min-voters or max-groups"));

        try {
            gateway.checkSetting(setting, value);
        } catch (IllegalArgumentException e) {
            throw invalid(setting.id() + " " + value + " is out of the server's range");
        }

        long old =
                calls.call(
                        userId,
                        sessionId,
                        clusterId,
                        client -> setting.valueIn(gateway.settings(client)));
        return writes.write(
                userId,
                sessionId,
                clusterId,
                "cluster-setting.set",
                setting.id(),
                (client, details) -> {
                    details.put("old", old).put("new", value);

                    try {
                        boolean restart = gateway.setSetting(client, setting, value, wait);
                        details.put("restart-required", restart);
                        return ChangeOutcome.done(restart);
                    } catch (ChangePendingException e) {
                        details.pending();
                        return ChangeOutcome.pending();
                    }
                });
    }

    @Override
    public boolean isSeed(long clusterId, String address) {
        Optional<Cluster> cluster = clusters.find(clusterId);

        if (cluster.isEmpty()) {
            return false;
        }

        List<String> seeds = cluster.get().nodes();

        if (seeds.contains(address)) {
            return true;
        }

        for (AddressMapping m : cluster.get().addressMap()) {
            if (m.from().equals(address) && seeds.contains(m.to())) {
                return true;
            }
        }

        return false;
    }

    private NodeView node(RatchetClient client, int nodeId) {
        for (NodeView n : gateway.nodes(client)) {
            if (n.id() == nodeId) {
                return n;
            }
        }

        throw new RefusedException(
                Reason.NOT_FOUND, "the cluster has no node " + nodeId, Map.of("retryable", false));
    }

    private static boolean port(String address) {
        int port = Integer.parseInt(address.substring(address.lastIndexOf(':') + 1));
        return port >= 1 && port <= 65535;
    }

    private static RefusedException invalid(String message) {
        return new RefusedException(Reason.INVALID, message);
    }
}
