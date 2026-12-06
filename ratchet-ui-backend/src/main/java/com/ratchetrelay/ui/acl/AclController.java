package com.ratchetrelay.ui.acl;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.auth.SessionUser;
import com.ratchetrelay.ui.rights.AclEdit;
import com.ratchetrelay.ui.rights.AclTableView;
import com.ratchetrelay.ui.rights.RightsService;
import com.ratchetrelay.ui.rights.RuleView;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/clusters/{id}/acls} and {@code /topics/{name}/acls}: the rules the user may see,
 * with the table's version and which view the user has ({@code /me}'s {@code can.acls}); views, not
 * audited. {@code POST /acls/changes}: a change, all rows or none, audited.
 */
@RestController
public class AclController {

    private final Acls acls;
    private final RightsService rights;

    AclController(Acls acls, RightsService rights) {
        this.acls = acls;
        this.rights = rights;
    }

    @GetMapping("/api/clusters/{id}/acls")
    AclTableResponse list(
            @PathVariable long id,
            @RequestParam(required = false) String principal,
            HttpServletRequest request) {
        long userId = userId();
        String sessionId = request.getSession().getId();
        return response(acls.list(userId, sessionId, id, principal), userId, sessionId, id);
    }

    @GetMapping("/api/clusters/{id}/topics/{name}/acls")
    AclTableResponse forTopic(
            @PathVariable long id, @PathVariable String name, HttpServletRequest request) {
        long userId = userId();
        String sessionId = request.getSession().getId();
        return response(acls.forTopic(userId, sessionId, id, name), userId, sessionId, id);
    }

    /** Changes rules, all or none; audited ({@code acl.change}). */
    @PostMapping("/api/clusters/{id}/acls/changes")
    AclChangeResponse change(
            @PathVariable long id, @RequestBody AclChangeRequest body, HttpServletRequest request) {
        if (body.version() == null) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID, "version is the table's version you read");
        }

        AclEdit.Builder edit = AclEdit.builder(body.version());

        for (RuleRequest r : orEmpty(body.grant())) {
            edit.grant(text(r.principal()), text(r.topic()), orEmpty(r.actions()));
        }

        for (RuleRequest r : orEmpty(body.revoke())) {
            edit.revoke(text(r.principal()), text(r.topic()), orEmpty(r.actions()));
        }

        for (String p : orEmpty(body.removePrincipals())) {
            edit.removePrincipal(text(p));
        }

        return new AclChangeResponse(
                acls.change(userId(), request.getSession().getId(), id, edit.build()));
    }

    private static <T> List<T> orEmpty(List<T> list) {
        if (list == null) {
            return List.of();
        }

        for (T t : list) {
            if (t == null) {
                throw new RefusedException(
                        RefusedException.Reason.INVALID, "a list holds a null entry");
            }
        }

        return list;
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private AclTableResponse response(
            AclTableView table, long userId, String sessionId, long clusterId) {
        List<RuleResponse> rules = new ArrayList<>();

        for (RuleView r : table.rules()) {
            rules.add(new RuleResponse(r.principal(), r.topic(), r.actions()));
        }

        String view = rights.me(userId, sessionId, clusterId, false).can().acls().id();
        return new AclTableResponse(table.version(), view, rules);
    }

    private static long userId() {
        return SessionUser.current()
                .orElseThrow(() ->
                        new RefusedException(
                                RefusedException.Reason.STATE, "a signed-in user is needed"))
                .id();
    }

    /**
     * The rules the user may see.
     *
     * @param version the whole table's version (for a change)
     * @param view {@code all}, {@code scoped} or {@code own}
     * @param rules the rules, in table order
     */
    record AclTableResponse(long version, String view, List<RuleResponse> rules) {}

    /**
     * One rule.
     *
     * @param principal the principal pattern
     * @param topic the topic pattern
     * @param actions the actions, lower case
     */
    record RuleResponse(String principal, String topic, List<String> actions) {}

    /**
     * An ACL change.
     *
     * @param version the table's version the user read
     * @param grant rules to add actions to
     * @param revoke rules to take actions from
     * @param removePrincipals principal patterns whose rules all go
     */
    record AclChangeRequest(
            Long version,
            List<RuleRequest> grant,
            List<RuleRequest> revoke,
            List<String> removePrincipals) {}

    /**
     * One row of a change.
     *
     * @param principal the principal pattern
     * @param topic the topic pattern
     * @param actions publish, consume, admin, monitor, or all
     */
    record RuleRequest(String principal, String topic, List<String> actions) {}

    /**
     * After a change.
     *
     * @param version the table's new version
     */
    record AclChangeResponse(long version) {}
}
