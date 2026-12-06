package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.LockedException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.acl.AclEdit;
import com.ratchetrelay.ui.model.acl.AclRuleSet;

/**
 * ACL rules of a cluster, as the signed-in user sees them: every rule for an admin on {@code *};
 * for a topic admin its own rules and those of the topics it covers; else its own rules (the server
 * decides what {@code ACL_LIST} shows). Reads are not audited (views); a change is ({@code
 * acl.change}).
 *
 * <p>Every method throws {@link RefusedException} for the refusals of {@code ClusterCalls} and
 * {@link LockedException} for a locked session.
 */
public interface AclService {

    /**
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param principal only rules whose principal pattern is exactly this text; null for all
     * @return the rules the user may see, with the table's version
     * @throws RefusedException INVALID for an empty principal
     */
    AclRuleSet list(long userId, String sessionId, long clusterId, String principal);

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
    AclRuleSet forTopic(long userId, String sessionId, long clusterId, String topic);

    /**
     * Changes the ACL table, all rows or none. The version is checked against a read first (409
     * {@code stale-version}, nothing sent). The server decides: an admin on {@code *} may change
     * any rule; a topic admin only rules whose topic pattern its admin patterns cover. On a topic
     * admin's {@code DENIED} the problem names the first row out of scope ({@code row}, {@code op},
     * {@code principal}, {@code topic}). After a change the cached rights of the session are
     * dropped: the user's own rules may have changed.
     *
     * @param userId the user
     * @param sessionId the session
     * @param clusterId the cluster
     * @param edit the change; actions may include {@code all}
     * @return the table's new version
     * @throws RefusedException INVALID for no row, more than {@value AclEdit#MAX_ROWS}, an empty or
     *     malformed pattern, or an unknown or missing action; STALE_VERSION when the table moved
     */
    long change(long userId, String sessionId, long clusterId, AclEdit edit);
}
