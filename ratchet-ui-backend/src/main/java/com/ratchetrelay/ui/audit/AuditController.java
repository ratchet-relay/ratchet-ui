package com.ratchetrelay.ui.audit;

import com.ratchetrelay.ui.api.Page;
import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.auth.SessionUser;
import com.ratchetrelay.ui.store.UserRepository;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reading the audit log, newest first, 100 events a page; {@code next} is the {@code before} of the
 * next page. Filters: {@code action} (a prefix when it ends with {@code .}), {@code outcome} (ok,
 * denied, failed, pending), {@code from} and {@code to} (ISO-8601 instants; from inclusive, to
 * exclusive), {@code cluster} (a cluster id), and for admins {@code user}. Views are not audited.
 */
@RestController
public class AuditController {

    private final AuditLog audit;
    private final UserRepository users;

    AuditController(AuditLog audit, UserRepository users) {
        this.audit = audit;
        this.users = users;
    }

    /** Every event, for UI admins. */
    @GetMapping("/api/admin/audit")
    Page<AuditView> all(
            @RequestParam(required = false) String user,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String outcome,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String before,
            @RequestParam(required = false) String cluster) {
        AuditQuery.Builder query = query(action, outcome, from, to, before, cluster);

        if (user != null && !user.isBlank()) {
            query.userId(number(user, "user"));
        }

        return page(audit.find(query.build()));
    }

    /**
     * The signed-in user's own events. Failed sign-ins of unknown accounts name no user, so they
     * are not among them (admins only).
     */
    @GetMapping("/api/session/audit")
    Page<AuditView> own(
            Authentication authentication,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String outcome,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String before,
            @RequestParam(required = false) String cluster) {
        long id = SessionUser.of(authentication).orElseThrow().id();
        return page(
                audit.find(query(action, outcome, from, to, before, cluster).userId(id).build()));
    }

    private static AuditQuery.Builder query(
            String action, String outcome, String from, String to, String before, String cluster) {
        AuditQuery.Builder query = AuditQuery.builder();

        if (cluster != null && !cluster.isBlank()) {
            query.clusterId(number(cluster, "cluster"));
        }

        if (action != null && !action.isBlank()) {
            query.action(action.strip());
        }

        if (outcome != null && !outcome.isBlank()) {
            try {
                query.outcome(AuditOutcome.fromId(outcome.strip()));
            } catch (IllegalArgumentException e) {
                throw new RefusedException(
                        RefusedException.Reason.INVALID,
                        "outcome is ok, denied, failed or pending");
            }
        }

        if (from != null && !from.isBlank()) {
            query.from(instant(from, "from"));
        }

        if (to != null && !to.isBlank()) {
            query.to(instant(to, "to"));
        }

        if (before != null && !before.isBlank()) {
            query.beforeId(number(before, "before"));
        }

        return query;
    }

    private Page<AuditView> page(List<AuditEvent> events) {
        Set<Long> ids = new HashSet<>();

        for (AuditEvent e : events) {
            e.userId().ifPresent(ids::add);
        }

        Map<Long, String> names = users.displayNames(ids);
        List<AuditView> out = new ArrayList<>();

        for (AuditEvent e : events) {
            Long userId = e.userId().orElse(null);
            out.add(
                    new AuditView(
                            e.id().orElseThrow(),
                            e.at().orElseThrow().toString(),
                            userId,
                            userId == null ? null : names.get(userId),
                            e.client().orElse(null),
                            e.action(),
                            e.target().orElse(null),
                            e.outcome().id(),
                            e.error().orElse(null),
                            e.details(),
                            e.clusterId().orElse(null),
                            e.principal().orElse(null)));
        }

        Long next =
                events.size() == AuditQuery.MAX_LIMIT
                        ? events.get(events.size() - 1).id().orElseThrow()
                        : null;
        return new Page<>(out, next);
    }

    private static Instant instant(String value, String name) {
        try {
            return Instant.parse(value.strip());
        } catch (DateTimeParseException e) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID,
                    name + " is an ISO-8601 instant, such as 2026-12-05T00:00:00Z");
        }
    }

    private static long number(String value, String name) {
        try {
            return Long.parseLong(value.strip());
        } catch (NumberFormatException e) {
            throw new RefusedException(RefusedException.Reason.INVALID, name + " is a number");
        }
    }

    /**
     * One event. {@code at}: ISO-8601 in UTC; {@code userName}: the user's name now, null when the
     * user is gone or none is known; {@code details}: facts by name, never secrets; {@code
     * clusterId} and {@code principal}: the cluster an event touches and the SPIFFE ID used there.
     */
    record AuditView(
            long id,
            String at,
            Long userId,
            String userName,
            String client,
            String action,
            String target,
            String outcome,
            String error,
            Map<String, String> details,
            Long clusterId,
            String principal) {}
}
