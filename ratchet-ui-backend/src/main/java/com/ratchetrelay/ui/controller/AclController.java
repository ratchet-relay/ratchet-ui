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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "ACLs", description = "The cluster's ACL rules the user may see, and changes to them.")
public class AclController {

  private final AclService acls;
  private final RightsService rights;

  AclController(AclService acls, RightsService rights) {
    this.acls = acls;
    this.rights = rights;
  }

  @GetMapping("/api/clusters/{id}/acls")
  @Operation(
      summary = "The ACL rules",
      description =
          "The rules the user may see, the table's version and the user's view (`/me`'s "
              + "`can.acls`); `principal` narrows them.")
  @ApiResponse(responseCode = "200", description = "The rules.")
  @ApiResponse(
      responseCode = "403",
      description = "`denied`: the certificate has no right to this (with `rightsChanged`).")
  @ApiResponse(responseCode = "404", description = "`not-found`: no such cluster.")
  @ApiResponse(responseCode = "409", description = "`no-certificate`, `certificate-expired`.")
  @ApiResponse(
      responseCode = "422",
      description = "`tls-refused`: the cluster refused the certificate.")
  @ApiResponse(
      responseCode = "423",
      description = "`locked`: unlock first (`unlockWith` names how).")
  @ApiResponse(responseCode = "502", description = "`connection-failed` or `server-error`.")
  @ApiResponse(
      responseCode = "503",
      description = "`retry`: the cluster is busy or between leaders; retryable.")
  @ApiResponse(responseCode = "504", description = "`timeout`: the cluster did not answer in time.")
  AclTableResponse list(
      @PathVariable long id,
      @RequestParam(required = false) String principal,
      HttpServletRequest request) {
    long userId = userId();
    String sessionId = request.getSession().getId();
    return response(acls.list(userId, sessionId, id, principal), userId, sessionId, id);
  }

  @GetMapping("/api/clusters/{id}/topics/{name}/acls")
  @Operation(summary = "The ACL rules of one topic")
  @ApiResponse(responseCode = "200", description = "The rules.")
  @ApiResponse(
      responseCode = "403",
      description = "`denied`: the certificate has no right to this (with `rightsChanged`).")
  @ApiResponse(responseCode = "404", description = "`not-found`: no such cluster or topic.")
  @ApiResponse(responseCode = "409", description = "`no-certificate`, `certificate-expired`.")
  @ApiResponse(
      responseCode = "422",
      description = "`tls-refused`: the cluster refused the certificate.")
  @ApiResponse(
      responseCode = "423",
      description = "`locked`: unlock first (`unlockWith` names how).")
  @ApiResponse(responseCode = "502", description = "`connection-failed` or `server-error`.")
  @ApiResponse(
      responseCode = "503",
      description = "`retry`: the cluster is busy or between leaders; retryable.")
  @ApiResponse(responseCode = "504", description = "`timeout`: the cluster did not answer in time.")
  AclTableResponse forTopic(
      @PathVariable long id, @PathVariable String name, HttpServletRequest request) {
    long userId = userId();
    String sessionId = request.getSession().getId();
    return response(acls.forTopic(userId, sessionId, id, name), userId, sessionId, id);
  }

  /** Changes rules, all or none; audited ({@code acl.change}). */
  @PostMapping("/api/clusters/{id}/acls/changes")
  @Operation(
      summary = "Change ACL rules",
      description =
          "Grants, revokes and principals removed, all or none, against the table's "
              + "`version` as read.")
  @ApiResponse(responseCode = "200", description = "Changed: the new version.")
  @ApiResponse(responseCode = "400", description = "`invalid`: no `version`, or a rule.")
  @ApiResponse(
      responseCode = "403",
      description = "`denied`: the certificate has no right to this (with `rightsChanged`).")
  @ApiResponse(responseCode = "404", description = "`not-found`: no such cluster.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`no-certificate`, `certificate-expired`, `stale-version` (with `version`), "
              + "`conflict`.")
  @ApiResponse(responseCode = "422", description = "`tls-refused`, or `rejected` by the cluster.")
  @ApiResponse(
      responseCode = "423",
      description = "`locked`: unlock first (`unlockWith` names how).")
  @ApiResponse(responseCode = "502", description = "`connection-failed` or `server-error`.")
  @ApiResponse(
      responseCode = "503",
      description = "`retry`: the cluster is busy or between leaders; retryable.")
  @ApiResponse(responseCode = "504", description = "`timeout`: the cluster did not answer in time.")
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
        throw new RefusedException(RefusedException.Reason.INVALID, "a list holds a null entry");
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
        .orElseThrow(
            () -> new RefusedException(RefusedException.Reason.STATE, "a signed-in user is needed"))
        .id();
  }
}
