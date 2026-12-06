package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.acl.AclChangeRequest;
import com.ratchetrelay.ui.dto.acl.AclChangeResponse;
import com.ratchetrelay.ui.dto.acl.AclRuleRequest;
import com.ratchetrelay.ui.dto.acl.AclRuleResponse;
import com.ratchetrelay.ui.dto.acl.AclTableResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.acl.AclEdit;
import com.ratchetrelay.ui.model.acl.AclRuleEntry;
import com.ratchetrelay.ui.model.acl.AclRuleSet;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.service.AclService;
import com.ratchetrelay.ui.service.RightsService;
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

    private final AclService acls;
    private final RightsService rights;

    AclController(AclService acls, RightsService rights) {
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

        for (AclRuleRequest r : orEmpty(body.grant())) {
            edit.grant(text(r.principal()), text(r.topic()), orEmpty(r.actions()));
        }

        for (AclRuleRequest r : orEmpty(body.revoke())) {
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
            AclRuleSet table, long userId, String sessionId, long clusterId) {
        List<AclRuleResponse> rules = new ArrayList<>();

        for (AclRuleEntry r : table.rules()) {
            rules.add(new AclRuleResponse(r.principal(), r.topic(), r.actions()));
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
}
