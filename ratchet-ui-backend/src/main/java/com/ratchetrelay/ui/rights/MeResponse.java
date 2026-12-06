package com.ratchetrelay.ui.rights;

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
        Instant checkedAt) {

    /**
     * One rule.
     *
     * @param principal the principal pattern
     * @param topic the topic pattern
     * @param actions the actions, lower case
     */
    public record RuleBody(String principal, String topic, List<String> actions) {}

    /**
     * @param rights the rights
     * @return the response
     */
    public static MeResponse of(Rights rights) {
        List<RuleBody> rules = new ArrayList<>();

        for (RuleView r : rights.rules()) {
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
                rights.checkedAt());
    }
}
