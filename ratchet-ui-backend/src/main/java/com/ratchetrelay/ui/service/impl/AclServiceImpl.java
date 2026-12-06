package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.ClusterCalls;
import com.ratchetrelay.ui.config.ClusterWrites;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.RefusedException.Reason;
import com.ratchetrelay.ui.model.acl.AclEdit;
import com.ratchetrelay.ui.model.acl.AclRuleEntry;
import com.ratchetrelay.ui.model.acl.AclRuleSet;
import com.ratchetrelay.ui.repository.AclRepository;
import com.ratchetrelay.ui.service.AclService;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.support.AclPatterns;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.StringJoiner;

/** The {@link AclService} over {@link ClusterCalls} and an {@link AclRepository}. */
public final class AclServiceImpl implements AclService {

    /** The actions in the order the server lists them; {@code all} stands for every one. */
    private static final List<String> ACTIONS = List.of("publish", "consume", "admin", "monitor");

    private static final String ALL = "all";

    private final ClusterCalls calls;
    private final ClusterWrites writes;
    private final AclRepository gateway;
    private final RightsService rights;

    /**
     * @param calls calls to the clusters
     * @param writes audited writes to the clusters
     * @param gateway the ACL calls
     * @param rights the users' rights: refreshed after a change, read to name a row after a denial
     */
    public AclServiceImpl(
            ClusterCalls calls, ClusterWrites writes, AclRepository gateway, RightsService rights) {
        this.calls = calls;
        this.writes = writes;
        this.gateway = gateway;
        this.rights = rights;
    }

    @Override
    public AclRuleSet list(long userId, String sessionId, long clusterId, String principal) {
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
    public AclRuleSet forTopic(long userId, String sessionId, long clusterId, String topic) {
        AclRuleSet all = calls.call(userId, sessionId, clusterId, gateway::list);
        List<AclRuleEntry> matching = new ArrayList<>();

        for (AclRuleEntry r : all.rules()) {
            if (AclPatterns.matches(r.topic(), topic)) {
                matching.add(r);
            }
        }

        return new AclRuleSet(all.version(), matching);
    }

    @Override
    public long change(long userId, String sessionId, long clusterId, AclEdit edit) {
        AclEdit checked = checked(edit);
        long version =
                calls.call(userId, sessionId, clusterId, client -> gateway.list(client).version());

        if (version != checked.version()) {
            throw new RefusedException(
                    Reason.STALE_VERSION,
                    "the ACL table changed since you read it: read it again and retry",
                    Map.of("retryable", false, "version", version));
        }

        long after;

        try {
            after =
                    writes.write(
                            userId,
                            sessionId,
                            clusterId,
                            "acl.change",
                            "acl",
                            (client, details) -> {
                                details.put("version-before", checked.version());
                                details.put("rows", rows(checked));
                                long v = gateway.change(client, checked);
                                details.put("version-after", v);
                                return v;
                            });
        } catch (RefusedException e) {
            throw explained(e, userId, sessionId, clusterId, checked);
        }

        rights.forget(sessionId, clusterId);
        return after;
    }

    /** A denial names the first row out of scope; a refused monitor grant says why. */
    private RefusedException explained(
            RefusedException e, long userId, String sessionId, long clusterId, AclEdit edit) {
        if (e.reason() == Reason.DENIED) {
            OptionalInt row;

            try {
                row = rights.me(userId, sessionId, clusterId, false).firstOutOfScope(edit);
            } catch (RuntimeException unknown) {
                return e;
            }

            if (row.isEmpty()) {
                return e;
            }

            AclEdit.Row r = edit.rows().get(row.getAsInt());
            return e.with("row", row.getAsInt())
                    .with("op", r.op().id())
                    .with("principal", r.principal())
                    .with("topic", r.topic());
        }

        if (e.reason() == Reason.INVALID
                && "BAD_REQUEST".equals(e.properties().get("code"))
                && grantsMonitorOnATopic(edit)) {
            return new RefusedException(
                    Reason.INVALID,
                    "monitor counts only on *: a topic admin cannot grant it",
                    e.properties());
        }

        return e;
    }

    private static boolean grantsMonitorOnATopic(AclEdit edit) {
        for (AclEdit.Row r : edit.rows()) {
            if (r.op() == AclEdit.Op.GRANT
                    && r.actions().contains("monitor")
                    && !AclPatterns.ALL.equals(r.topic())) {
                return true;
            }
        }

        return false;
    }

    /** The rows for the audit details: principals and patterns are not secrets. */
    private static String rows(AclEdit edit) {
        StringJoiner out = new StringJoiner("; ");

        for (AclEdit.Row r : edit.rows()) {
            out.add(r.toString());
        }

        return out.toString();
    }

    /**
     * The edit checked, with each row's actions in the server's order and {@code all} spelled out.
     */
    static AclEdit checked(AclEdit edit) {
        List<AclEdit.Row> rows = edit.rows();

        if (rows.isEmpty()) {
            throw invalid("name at least one row to grant, revoke or remove");
        }

        if (rows.size() > AclEdit.MAX_ROWS) {
            throw invalid(
                    "at most " + AclEdit.MAX_ROWS + " rows in one change, not " + rows.size());
        }

        AclEdit.Builder out = AclEdit.builder(edit.version());

        for (AclEdit.Row r : rows) {
            if (!AclPatterns.isPattern(r.principal())) {
                throw invalid(
                        "a principal is a SPIFFE ID, or a prefix that ends in *: \""
                                + r.principal()
                                + "\"");
            }

            switch (r.op()) {
                case GRANT -> out.grant(r.principal(), topic(r), actions(r));
                case REVOKE -> out.revoke(r.principal(), topic(r), actions(r));
                case REMOVE_PRINCIPAL -> out.removePrincipal(r.principal());
            }
        }

        return out.build();
    }

    private static String topic(AclEdit.Row r) {
        if (!AclPatterns.isPattern(r.topic())) {
            throw invalid("a topic is a name, or a prefix that ends in *: \"" + r.topic() + "\"");
        }

        return r.topic();
    }

    private static List<String> actions(AclEdit.Row r) {
        if (r.actions().isEmpty()) {
            throw invalid("name at least one action for " + r.principal() + " on " + r.topic());
        }

        Set<String> asked = new HashSet<>();

        for (String a : r.actions()) {
            String action = a == null ? "" : a.toLowerCase(Locale.ROOT);

            if (!ACTIONS.contains(action) && !ALL.equals(action)) {
                throw invalid(
                        "an action is publish, consume, admin, monitor or all, not \"" + a + "\"");
            }

            asked.add(action);
        }

        if (asked.contains(ALL)) {
            return ACTIONS;
        }

        List<String> out = new ArrayList<>();

        for (String a : ACTIONS) {
            if (asked.contains(a)) {
                out.add(a);
            }
        }

        return out;
    }

    private static RefusedException invalid(String message) {
        return new RefusedException(Reason.INVALID, message);
    }
}
