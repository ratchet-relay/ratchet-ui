package com.ratchetrelay.ui.node;

import com.ratchetrelay.client.NodeAddress;
import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.cluster.ClusterHealth;
import com.ratchetrelay.client.cluster.ClusterSettings;
import com.ratchetrelay.client.cluster.DataGroupInfo;
import com.ratchetrelay.client.cluster.HealthReason;
import com.ratchetrelay.client.cluster.NodeHealth;
import com.ratchetrelay.client.cluster.NodeInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** The {@link NodeGateway} over the SDK's {@code cluster()}. */
public final class SdkNodeGateway implements NodeGateway {

    @Override
    public List<NodeView> nodes(RatchetClient client) {
        return nodes(client.cluster().listNodes());
    }

    @Override
    public ClusterHealthView health(RatchetClient client) {
        ClusterHealth h = client.cluster().health();
        return new ClusterHealthView(h.worstState().name(), nodes(h.nodes()));
    }

    @Override
    public NodeHealthView nodeHealth(RatchetClient client, String address) {
        return health(client.cluster().health(NodeAddress.parse(address)));
    }

    @Override
    public List<GroupView> groups(RatchetClient client) {
        List<GroupView> out = new ArrayList<>();

        for (DataGroupInfo g : client.cluster().listGroups()) {
            out.add(
                    GroupView.builder(g.name())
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
    public ClusterSettingsView settings(RatchetClient client) {
        ClusterSettings s = client.cluster().getSettings();
        return new ClusterSettingsView(
                s.maxFrameBytes(), s.maxInflightAppends(), s.minVoters(), s.maxGroups());
    }

    private static List<NodeView> nodes(List<NodeInfo> infos) {
        List<NodeView> out = new ArrayList<>();

        for (NodeInfo n : infos) {
            out.add(
                    NodeView.builder(n.id(), n.address().toString())
                            .voting(n.isVoting())
                            .readOnly(n.isReadOnly())
                            .answering(n.isAnsweringNode())
                            .health(health(n.health()))
                            .healthReportAge(n.healthReportAge().orElse(null))
                            .build());
        }

        return out;
    }

    private static NodeHealthView health(NodeHealth h) {
        TreeSet<String> reasons = new TreeSet<>();

        for (HealthReason r : h.reasons()) {
            reasons.add(r.name());
        }

        return new NodeHealthView(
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
