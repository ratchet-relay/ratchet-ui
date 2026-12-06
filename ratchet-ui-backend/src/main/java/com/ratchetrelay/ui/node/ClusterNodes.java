package com.ratchetrelay.ui.node;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.user.LockedException;
import java.util.List;

/**
 * Nodes, health, data groups and cluster settings of a cluster, as the signed-in user. The server
 * decides every call ({@code monitor} or {@code admin} on {@code *} for these reads). Not audited
 * (views).
 *
 * <p>Every method throws {@link RefusedException} for the refusals of {@code ClusterCalls} and
 * {@link LockedException} for a locked session.
 */
public interface ClusterNodes {

    /**
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @return the nodes, in the server's order
     */
    List<NodeView> nodes(long userId, String sessionId, long clusterId);

    /**
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @return the cluster's health
     */
    ClusterHealthView health(long userId, String sessionId, long clusterId);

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
    NodeHealthView nodeHealth(long userId, String sessionId, long clusterId, int nodeId);

    /**
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @return the data groups
     */
    List<GroupView> groups(long userId, String sessionId, long clusterId);

    /**
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @return the cluster settings
     */
    ClusterSettingsView settings(long userId, String sessionId, long clusterId);
}
