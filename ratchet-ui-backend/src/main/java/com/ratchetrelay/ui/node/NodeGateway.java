package com.ratchetrelay.ui.node;

import com.ratchetrelay.client.RatchetClient;
import java.util.List;

/**
 * Node, health, group and settings reads through a client, as UI values. The SDK implementation is
 * the only class that touches the SDK's cluster values; tests put a fake in its place.
 */
public interface NodeGateway {

    /**
     * @param client the client
     * @return the nodes, in the server's order
     */
    List<NodeView> nodes(RatchetClient client);

    /**
     * @param client the client
     * @return the cluster's health
     */
    ClusterHealthView health(RatchetClient client);

    /**
     * Asks one node for its own live health; that node only, never redirected.
     *
     * @param client the client
     * @param address the node's address, as it advertises itself
     * @return its health
     */
    NodeHealthView nodeHealth(RatchetClient client, String address);

    /**
     * @param client the client
     * @return the data groups: the cluster group, the default group, then the rest
     */
    List<GroupView> groups(RatchetClient client);

    /**
     * @param client the client
     * @return the cluster settings
     */
    ClusterSettingsView settings(RatchetClient client);
}
