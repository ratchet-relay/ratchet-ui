package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.audit.AuditEventResponse;
import com.ratchetrelay.ui.dto.common.PageResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.repository.UserRepository;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.service.AuditService;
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

    private final AuditService audit;
    private final UserRepository users;

    AuditController(AuditService audit, UserRepository users) {
        this.audit = audit;
        this.users = users;
    }

    /** Every event, for UI admins. */
    @GetMapping("/api/admin/audit")
    PageResponse<AuditEventResponse> all(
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
    PageResponse<AuditEventResponse> own(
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

    private PageResponse<AuditEventResponse> page(List<AuditEvent> events) {
        Set<Long> ids = new HashSet<>();

        for (AuditEvent e : events) {
            e.userId().ifPresent(ids::add);
        }

        Map<Long, String> names = users.displayNames(ids);
        List<AuditEventResponse> out = new ArrayList<>();

        for (AuditEvent e : events) {
            Long userId = e.userId().orElse(null);
            out.add(
                    new AuditEventResponse(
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
        return new PageResponse<>(out, next);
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
}
