package com.ratchetrelay.ui.repository;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.ui.model.node.ClusterHealthStatus;
import com.ratchetrelay.ui.model.node.ClusterSetting;
import com.ratchetrelay.ui.model.node.ClusterSettingValues;
import com.ratchetrelay.ui.model.node.DataGroup;
import com.ratchetrelay.ui.model.node.Node;
import com.ratchetrelay.ui.model.node.NodeHealthStatus;
import java.time.Duration;
import java.util.List;

/**
 * Node, health, group and settings reads through a client, as UI values. The SDK implementation is
 * the only class that touches the SDK's cluster values; tests put a fake in its place.
 */
public interface NodeRepository {

    /**
     * @param client the client
     * @return the nodes, in the server's order
     */
    List<Node> nodes(RatchetClient client);

    /**
     * @param client the client
     * @return the cluster's health
     */
    ClusterHealthStatus health(RatchetClient client);

    /**
     * Asks one node for its own live health; that node only, never redirected.
     *
     * @param client the client
     * @param address the node's address, as it advertises itself
     * @return its health
     */
    NodeHealthStatus nodeHealth(RatchetClient client, String address);

    /**
     * @param client the client
     * @return the data groups: the cluster group, the default group, then the rest
     */
    List<DataGroup> groups(RatchetClient client);

    /**
     * @param client the client
     * @return the cluster settings
     */
    ClusterSettingValues settings(RatchetClient client);

    /**
     * Adds a forming node to the cluster and waits as asked.
     *
     * @param client the client
     * @param address the node's address, as in its certificate
     * @param readOnly true for a member that never votes
     * @param waitForVoter true to wait until it votes (not for a read-only node), else until the
     *     leader lists it
     * @param wait how long to wait after the leader accepted it
     * @return the new member
     * @throws com.ratchetrelay.client.exception.ChangePendingException when the wait ran out
     */
    Node add(
            RatchetClient client,
            String address,
            boolean readOnly,
            boolean waitForVoter,
            Duration wait);

    /**
     * Makes a member a voter.
     *
     * @param client the client
     * @param address the node's address
     * @param wait how long to wait
     * @return the member after
     * @throws com.ratchetrelay.client.exception.ChangePendingException when the wait ran out
     */
    Node promote(RatchetClient client, String address, Duration wait);

    /**
     * Removes a member.
     *
     * @param client the client
     * @param address the node's address
     * @param wait how long to wait
     * @throws com.ratchetrelay.client.exception.ChangePendingException when the wait ran out
     */
    void remove(RatchetClient client, String address, Duration wait);

    /**
     * Moves a data group's leadership.
     *
     * @param client the client
     * @param group the group's name
     * @param to the address of the node to lead it; null to let the leader pick
     * @param wait how long to wait
     * @return the new leader
     * @throws com.ratchetrelay.client.exception.ChangePendingException when the wait ran out
     */
    Node transferLeader(RatchetClient client, String group, String to, Duration wait);

    /**
     * Checks a setting's value against the SDK's ranges; sends nothing.
     *
     * @param setting the setting
     * @param value its new value
     * @throws IllegalArgumentException when out of range
     */
    void checkSetting(ClusterSetting setting, long value);

    /**
     * Sets one cluster setting.
     *
     * @param client the client
     * @param setting the setting
     * @param value its new value, checked by {@link #checkSetting}
     * @param wait how long to wait
     * @return whether the nodes need a restart to use it
     * @throws com.ratchetrelay.client.exception.ChangePendingException when the wait ran out
     */
    boolean setSetting(RatchetClient client, ClusterSetting setting, long value, Duration wait);
}
