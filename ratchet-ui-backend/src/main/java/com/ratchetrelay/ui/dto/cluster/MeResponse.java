package com.ratchetrelay.ui.dto.cluster;

import com.ratchetrelay.ui.model.acl.AclRuleEntry;
import com.ratchetrelay.ui.model.acl.Capabilities;
import com.ratchetrelay.ui.model.acl.Rights;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * A user's rights on a cluster, as {@code GET /api/clusters/{id}/me} answers. {@code rightsKnown}
 * is false when the cluster refused the list (an old server). {@code rules}: the user's own rules
 * only.
 *
 * @param clusterId the cluster
 * @param principal the user's SPIFFE ID there
 * @param rightsKnown whether the cluster answered the list
 * @param admin admin on {@code *}
 * @param monitor monitor (or admin) on {@code *}
 * @param topicAdmin topic patterns the user is admin on
 * @param publish topic patterns the user may publish to
 * @param consume topic patterns the user may consume
 * @param rules the user's own rules
 * @param tableVersion the ACL table's version, null when unknown
 * @param checkedAt when the list was read
 * @param can what the rules allow, for the browser to hide the rest
 */
public record MeResponse(
        long clusterId,
        String principal,
        boolean rightsKnown,
        boolean admin,
        boolean monitor,
        List<String> topicAdmin,
        List<String> publish,
        List<String> consume,
        List<RuleBody> rules,
        Long tableVersion,
        Instant checkedAt,
        CanBody can) {

    /**
     * One rule.
     *
     * @param principal the principal pattern
     * @param topic the topic pattern
     * @param actions the actions, lower case
     */
    public record RuleBody(String principal, String topic, List<String> actions) {}

    /**
     * What the rules allow on the cluster (u4.md section 3).
     *
     * @param nodes may list nodes
     * @param health may read health
     * @param groups may list data groups
     * @param settings may read the cluster settings
     * @param changeSettings may change them
     * @param membership may add, promote and remove nodes
     * @param transferLeader may move a group's leader
     * @param transactions may commit and roll back prepared transactions
     * @param acls {@code all}, {@code scoped} or {@code own}
     * @param topicAdmin topic patterns the user is admin on
     * @param publish topic patterns the user may publish to
     * @param consume topic patterns the user may consume
     */
    public record CanBody(
            boolean nodes,
            boolean health,
            boolean groups,
            boolean settings,
            boolean changeSettings,
            boolean membership,
            boolean transferLeader,
            boolean transactions,
            String acls,
            List<String> topicAdmin,
            List<String> publish,
            List<String> consume) {

        /**
         * @param c the capabilities
         * @return the body
         */
        public static CanBody of(Capabilities c) {
            return new CanBody(
                    c.nodes(),
                    c.health(),
                    c.groups(),
                    c.settings(),
                    c.changeSettings(),
                    c.membership(),
                    c.transferLeader(),
                    c.transactions(),
                    c.acls().id(),
                    c.topicAdmin(),
                    c.publish(),
                    c.consume());
        }
    }

    /**
     * @param rights the rights
     * @return the response
     */
    public static MeResponse of(Rights rights) {
        List<RuleBody> rules = new ArrayList<>();

        for (AclRuleEntry r : rights.rules()) {
            rules.add(new RuleBody(r.principal(), r.topic(), r.actions()));
        }

        return new MeResponse(
                rights.clusterId(),
                rights.principal(),
                rights.rightsKnown(),
                rights.admin(),
                rights.monitor(),
                rights.topicAdmin(),
                rights.publish(),
                rights.consume(),
                rules,
                rights.tableVersion().orElse(null),
                rights.checkedAt(),
                CanBody.of(rights.can()));
    }
}
