package com.ratchetrelay.ui.acl;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.rights.AclTableView;
import com.ratchetrelay.ui.user.LockedException;

/**
 * ACL rules of a cluster, as the signed-in user sees them: every rule for an admin on {@code *};
 * for a topic admin its own rules and those of the topics it covers; else its own rules (the server
 * decides what {@code ACL_LIST} shows). Not audited (views).
 *
 * <p>Every method throws {@link RefusedException} for the refusals of {@code ClusterCalls} and
 * {@link LockedException} for a locked session.
 */
public interface Acls {

    /**
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param principal only rules whose principal pattern is exactly this text; null for all
     * @return the rules the user may see, with the table's version
     * @throws RefusedException INVALID for an empty principal
     */
    AclTableView list(long userId, String sessionId, long clusterId, String principal);

    /**
     * The rules whose topic pattern matches a topic's name (the server's match), among those the
     * user may see.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param topic the topic's name
     * @return those rules, with the table's version
     */
    AclTableView forTopic(long userId, String sessionId, long clusterId, String topic);
}
