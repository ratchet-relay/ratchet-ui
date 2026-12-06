package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.cluster.ChangeOutcome;
import com.ratchetrelay.ui.model.node.ClusterHealthStatus;
import com.ratchetrelay.ui.model.node.ClusterSettingValues;
import com.ratchetrelay.ui.model.node.DataGroup;
import com.ratchetrelay.ui.model.node.Node;
import com.ratchetrelay.ui.model.node.NodeHealthStatus;
import java.util.List;

/**
 * Nodes, health, data groups and cluster settings of a cluster, as the signed-in user. The server
 * decides every call: {@code monitor} or {@code admin} on {@code *} for the reads, {@code admin} on
 * {@code *} for the changes. Reads are not audited (views); changes are ({@code node.add}, {@code
 * node.promote}, {@code node.remove}, {@code group.transfer-leader}, {@code cluster-setting.set}).
 * A change waits for the cluster up to a set time (30 seconds by default); when the wait runs out
 * the change is pending ({@link ChangeOutcome#pending()}, audited {@code pending}): it may still
 * finish.
 *
 * <p>Every method throws {@link RefusedException} for the refusals of {@code ClusterCalls} and
 * {@link LockedException} for a locked session.
 */
public interface ClusterNodeService {

    /**
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @return the nodes, in the server's order
     */
    List<Node> nodes(long userId, String sessionId, long clusterId);

    /**
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @return the cluster's health
     */
    ClusterHealthStatus health(long userId, String sessionId, long clusterId);

    /**
     * One node's own live health: the node is found by id in the node list.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param nodeId the node's id
     * @return its health
     * @throws RefusedException NOT_FOUND when no node has that id
     */
    NodeHealthStatus nodeHealth(long userId, String sessionId, long clusterId, int nodeId);

    /**
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @return the data groups
     */
    List<DataGroup> groups(long userId, String sessionId, long clusterId);

    /**
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @return the cluster settings
     */
    ClusterSettingValues settings(long userId, String sessionId, long clusterId);

    /**
     * Adds a forming node. The cluster entry's own node list (the seeds the UI dials) is not
     * changed: {@link #isSeed} tells whether the node is one.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param address the node's address, {@code host:port} as in its certificate
     * @param readOnly true for a member that never votes
     * @param waitFor {@code MEMBER} (the default when null) or {@code VOTER}
     * @return the new member, or pending
     * @throws RefusedException INVALID for an address not {@code host:port}, an unknown waitFor, or
     *     a read-only node waited for as a voter
     */
    ChangeOutcome<Node> add(
            long userId,
            String sessionId,
            long clusterId,
            String address,
            boolean readOnly,
            String waitFor);

    /**
     * Makes a member a voter.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param nodeId the node's id
     * @return the member after, or pending
     * @throws RefusedException NOT_FOUND for no node with that id
     */
    ChangeOutcome<Node> promote(long userId, String sessionId, long clusterId, int nodeId);

    /**
     * Removes a member.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param nodeId the node's id
     * @return the node as listed before its removal, or pending
     * @throws RefusedException NOT_FOUND for no node with that id; RETRY ({@code MEMBER_IS_LEADER})
     *     while it leads a data group
     */
    ChangeOutcome<Node> remove(long userId, String sessionId, long clusterId, int nodeId);

    /**
     * Moves a data group's leadership.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param group the group's name
     * @param toNodeId the node to lead it; null to let the leader pick
     * @return the new leader's id, or pending
     * @throws RefusedException NOT_FOUND for no node with that id; RETRY when another node won
     *     ({@code leader} names it)
     */
    ChangeOutcome<Integer> transferLeader(
            long userId, String sessionId, long clusterId, String group, Integer toNodeId);

    /**
     * Sets one cluster setting.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param name the setting, in kebab case ({@code max-frame-bytes}, {@code
     *     max-inflight-appends}, {@code min-voters}, {@code max-groups})
     * @param value its new value
     * @return whether the nodes need a restart to use it, or pending
     * @throws RefusedException NOT_FOUND for an unknown setting; INVALID for a value out of the
     *     server's range (nothing sent)
     */
    ChangeOutcome<Boolean> setSetting(
            long userId, String sessionId, long clusterId, String name, long value);

    /**
     * Whether a node is one of the cluster entry's seeds, as given or through its address map.
     *
     * @param clusterId the cluster
     * @param address the node's address, as it advertises it
     * @return whether the UI dials it
     */
    boolean isSeed(long clusterId, String address);
}
