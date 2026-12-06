package com.ratchetrelay.ui.repository.impl;

import com.ratchetrelay.client.NodeAddress;
import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.cluster.ClusterHealth;
import com.ratchetrelay.client.cluster.ClusterSettings;
import com.ratchetrelay.client.cluster.DataGroupInfo;
import com.ratchetrelay.client.cluster.DataGroups;
import com.ratchetrelay.client.cluster.HealthReason;
import com.ratchetrelay.client.cluster.NodeHealth;
import com.ratchetrelay.client.cluster.NodeInfo;
import com.ratchetrelay.client.cluster.Nodes;
import com.ratchetrelay.client.cluster.SettingResult;
import com.ratchetrelay.client.cluster.Settings;
import com.ratchetrelay.client.cluster.WaitFor;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.node.ClusterHealthStatus;
import com.ratchetrelay.ui.model.node.ClusterSetting;
import com.ratchetrelay.ui.model.node.ClusterSettingValues;
import com.ratchetrelay.ui.model.node.DataGroup;
import com.ratchetrelay.ui.model.node.Node;
import com.ratchetrelay.ui.model.node.NodeHealthStatus;
import com.ratchetrelay.ui.repository.NodeRepository;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** The {@link NodeRepository} over the SDK's {@code cluster()}. */
public final class NodeRepositoryImpl implements NodeRepository {

    @Override
    public List<Node> nodes(RatchetClient client) {
        return nodes(client.cluster().listNodes());
    }

    @Override
    public ClusterHealthStatus health(RatchetClient client) {
        ClusterHealth h = client.cluster().health();
        return new ClusterHealthStatus(h.worstState().name(), nodes(h.nodes()));
    }

    @Override
    public NodeHealthStatus nodeHealth(RatchetClient client, String address) {
        return health(client.cluster().health(NodeAddress.parse(address)));
    }

    @Override
    public List<DataGroup> groups(RatchetClient client) {
        List<DataGroup> out = new ArrayList<>();

        for (DataGroupInfo g : client.cluster().listGroups()) {
            out.add(
                    DataGroup.builder(g.name())
                            .clusterGroup(g.isClusterGroup())
                            .defaultGroup(g.isDefaultGroup())
                            .leader(g.leader().map(NodeInfo::id).orElse(null))
                            .members(ids(g.members()))
                            .voters(ids(g.voters()))
                            .learners(ids(g.learners()))
                            .topicCount(g.topicCount())
                            .txlogBytes(g.txlogBytes())
                            .zoneFilter(g.zoneFilter().orElse(null))
                            .tagFilters(g.tagFilters())
                            .degraded(g.isDegraded())
                            .hostedByAnsweringNode(g.isHostedByAnsweringNode())
                            .transferRunning(g.isLeaderTransferRunning())
                            .build());
        }

        return out;
    }

    @Override
    public ClusterSettingValues settings(RatchetClient client) {
        ClusterSettings s = client.cluster().getSettings();
        return new ClusterSettingValues(
                s.maxFrameBytes(), s.maxInflightAppends(), s.minVoters(), s.maxGroups());
    }

    @Override
    public Node add(
            RatchetClient client,
            String address,
            boolean readOnly,
            boolean waitForVoter,
            Duration wait) {
        Nodes nodes = client.cluster().nodes();
        NodeAddress node = NodeAddress.parse(address);

        try {
            return view(
                    readOnly
                            ? nodes.addReadOnly(node, wait)
                            : nodes.add(node, waitForVoter ? WaitFor.VOTER : WaitFor.MEMBER, wait));
        } catch (IllegalStateException e) {
            // The SDK's own check, before sending: fewer than 2 voters, or 16 members.
            throw new RefusedException(
                    RefusedException.Reason.CONFLICT,
                    "the cluster cannot take another node: it needs 2 or more voters and fewer"
                            + " than 16 members",
                    Map.of("retryable", false));
        }
    }

    @Override
    public Node promote(RatchetClient client, String address, Duration wait) {
        return view(client.cluster().nodes().promote(NodeAddress.parse(address), wait));
    }

    @Override
    public void remove(RatchetClient client, String address, Duration wait) {
        client.cluster().nodes().remove(NodeAddress.parse(address), wait);
    }

    @Override
    public Node transferLeader(RatchetClient client, String group, String to, Duration wait) {
        DataGroups groups = client.cluster().groups();
        NodeInfo leader =
                to == null
                        ? groups.transferLeader(group, wait)
                        : groups.transferLeader(group, NodeAddress.parse(to), wait);
        return view(leader);
    }

    @Override
    public void checkSetting(ClusterSetting setting, long value) {
        ClusterSettings.Builder b = ClusterSettings.builder();

        switch (setting) {
            case MAX_FRAME_BYTES -> b.maxFrameBytes(value);
            case MAX_INFLIGHT_APPENDS -> b.maxInflightAppends(asInt(value));
            case MIN_VOTERS -> b.minVoters(asInt(value));
            case MAX_GROUPS -> b.maxGroups(asInt(value));
        }
    }

    @Override
    public boolean setSetting(
            RatchetClient client, ClusterSetting setting, long value, Duration wait) {
        Settings s = client.cluster().settings();
        SettingResult result =
                switch (setting) {
                    case MAX_FRAME_BYTES -> s.setMaxFrameBytes(value, wait);
                    case MAX_INFLIGHT_APPENDS -> s.setMaxInflightAppends(asInt(value), wait);
                    case MIN_VOTERS -> s.setMinVoters(asInt(value), wait);
                    case MAX_GROUPS -> s.setMaxGroups(asInt(value), wait);
                };
        return result.restartRequired();
    }

    private static int asInt(long value) {
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("not a 32-bit count: " + value);
        }

        return (int) value;
    }

    private static List<Node> nodes(List<NodeInfo> infos) {
        List<Node> out = new ArrayList<>();

        for (NodeInfo n : infos) {
            out.add(view(n));
        }

        return out;
    }

    private static Node view(NodeInfo n) {
        return Node.builder(n.id(), n.address().toString())
                .voting(n.isVoting())
                .readOnly(n.isReadOnly())
                .answering(n.isAnsweringNode())
                .health(health(n.health()))
                .healthReportAge(n.healthReportAge().orElse(null))
                .build();
    }

    private static NodeHealthStatus health(NodeHealth h) {
        TreeSet<String> reasons = new TreeSet<>();

        for (HealthReason r : h.reasons()) {
            reasons.add(r.name());
        }

        return new NodeHealthStatus(
                h.state().name(), new ArrayList<>(reasons), h.unknownReasonBits());
    }

    private static List<Integer> ids(List<NodeInfo> nodes) {
        List<Integer> out = new ArrayList<>();

        for (NodeInfo n : nodes) {
            out.add(n.id());
        }

        return out;
    }
}
