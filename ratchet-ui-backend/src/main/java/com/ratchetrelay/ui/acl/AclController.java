package com.ratchetrelay.ui.acl;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.auth.SessionUser;
import com.ratchetrelay.ui.rights.AclTableView;
import com.ratchetrelay.ui.rights.RightsService;
import com.ratchetrelay.ui.rights.RuleView;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/clusters/{id}/acls} and {@code /topics/{name}/acls}: the rules the user may see,
 * with the table's version and which view the user has ({@code /me}'s {@code can.acls}). Not
 * audited (views).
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
}
