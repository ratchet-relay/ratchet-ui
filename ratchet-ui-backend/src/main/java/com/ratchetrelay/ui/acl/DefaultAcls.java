package com.ratchetrelay.ui.acl;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.rights.AclGateway;
import com.ratchetrelay.ui.rights.AclPatterns;
import com.ratchetrelay.ui.rights.AclTableView;
import com.ratchetrelay.ui.rights.ClusterCalls;
import com.ratchetrelay.ui.rights.RuleView;
import java.util.ArrayList;
import java.util.List;

/** The {@link Acls} over {@link ClusterCalls} and an {@link AclGateway}. */
public final class DefaultAcls implements Acls {

    private final ClusterCalls calls;
    private final AclGateway gateway;

    /**
     * @param calls calls to the clusters
     * @param gateway the reads
     */
    public DefaultAcls(ClusterCalls calls, AclGateway gateway) {
        this.calls = calls;
        this.gateway = gateway;
    }

    @Override
    public AclTableView list(long userId, String sessionId, long clusterId, String principal) {
        if (principal == null) {
            return calls.call(userId, sessionId, clusterId, gateway::list);
        }

        if (principal.isBlank()) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID, "principal must not be empty");
        }

        return calls.call(userId, sessionId, clusterId, client -> gateway.list(client, principal));
    }

    @Override
    public AclTableView forTopic(long userId, String sessionId, long clusterId, String topic) {
        AclTableView all = calls.call(userId, sessionId, clusterId, gateway::list);
        List<RuleView> matching = new ArrayList<>();

        for (RuleView r : all.rules()) {
            if (AclPatterns.matches(r.topic(), topic)) {
                matching.add(r);
            }
        }

        return new AclTableView(all.version(), matching);
    }
}
