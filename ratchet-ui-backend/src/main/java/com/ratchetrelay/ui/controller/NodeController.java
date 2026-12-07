package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.node.ClusterHealthResponse;
import com.ratchetrelay.ui.dto.node.NodeAddRequest;
import com.ratchetrelay.ui.dto.node.NodeHealthResponse;
import com.ratchetrelay.ui.dto.node.NodeListResponse;
import com.ratchetrelay.ui.dto.node.NodeMemberResponse;
import com.ratchetrelay.ui.dto.node.NodeRemovedResponse;
import com.ratchetrelay.ui.dto.node.NodeResponse;
import com.ratchetrelay.ui.dto.node.PendingResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.cluster.ChangeOutcome;
import com.ratchetrelay.ui.model.node.ClusterHealthStatus;
import com.ratchetrelay.ui.model.node.Node;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.service.ClusterNodeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/clusters/{id}/nodes}, {@code /health} and {@code /nodes/{nodeId}/health}. Not
 * audited (views).
 */
@RestController
@Tag(
    name = "Nodes",
    description = "The cluster's nodes and their health; add, promote and remove members.")
public class NodeController {

  private final ClusterNodeService nodes;

  NodeController(ClusterNodeService nodes) {
    this.nodes = nodes;
  }

  @GetMapping("/api/clusters/{id}/nodes")
  @Operation(summary = "The nodes")
  @ApiResponse(responseCode = "200", description = "The nodes.")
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
  NodeListResponse nodes(@PathVariable long id, HttpServletRequest request) {
    return new NodeListResponse(
        NodeResponse.of(nodes.nodes(userId(), request.getSession().getId(), id)));
  }

  @GetMapping("/api/clusters/{id}/health")
  @Operation(summary = "The cluster's health")
  @ApiResponse(responseCode = "200", description = "The worst state and each node's.")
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
  ClusterHealthResponse health(@PathVariable long id, HttpServletRequest request) {
    ClusterHealthStatus h = nodes.health(userId(), request.getSession().getId(), id);
    return new ClusterHealthResponse(h.worst(), NodeResponse.of(h.nodes()));
  }

  @GetMapping("/api/clusters/{id}/nodes/{nodeId}/health")
  @Operation(summary = "One node's health")
  @ApiResponse(responseCode = "200", description = "The node's health report.")
  @ApiResponse(
      responseCode = "403",
      description = "`denied`: the certificate has no right to this (with `rightsChanged`).")
  @ApiResponse(responseCode = "404", description = "`not-found`: no such cluster or node.")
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
  NodeHealthResponse nodeHealth(
      @PathVariable long id, @PathVariable int nodeId, HttpServletRequest request) {
    return NodeHealthResponse.of(
        nodes.nodeHealth(userId(), request.getSession().getId(), id, nodeId));
  }

  /** 201 with the new member, or 202 {@code {"done": false}} when the wait ran out. */
  @PostMapping("/api/clusters/{id}/nodes")
  @Operation(
      summary = "Add a node",
      description =
          "Waits for the change (or the body's `waitFor`), then answers 202 if the wait "
              + "runs out.")
  @ApiResponse(
      responseCode = "201",
      description = "Added: the new member.",
      content = @Content(schema = @Schema(implementation = NodeMemberResponse.class)))
  @ApiResponse(
      responseCode = "202",
      description = "The wait ran out: `{\"done\": false}`; the change may still finish.",
      content = @Content(schema = @Schema(implementation = PendingResponse.class)))
  @ApiResponse(responseCode = "400", description = "`invalid`: the address.")
  @ApiResponse(
      responseCode = "403",
      description = "`denied`: the certificate has no right to this (with `rightsChanged`).")
  @ApiResponse(responseCode = "404", description = "`not-found`: no such cluster.")
  @ApiResponse(
      responseCode = "409",
      description = "`no-certificate`, `certificate-expired`, `conflict`.")
  @ApiResponse(responseCode = "422", description = "`tls-refused`, or `rejected` by the cluster.")
  @ApiResponse(
      responseCode = "423",
      description = "`locked`: unlock first (`unlockWith` names how).")
  @ApiResponse(responseCode = "502", description = "`connection-failed` or `server-error`.")
  @ApiResponse(
      responseCode = "503",
      description = "`retry`: the cluster is busy or between leaders; retryable.")
  @ApiResponse(responseCode = "504", description = "`timeout`: the cluster did not answer in time.")
  ResponseEntity<Object> add(
      @PathVariable long id, @RequestBody NodeAddRequest body, HttpServletRequest request) {
    ChangeOutcome<Node> added =
        nodes.add(
            userId(),
            request.getSession().getId(),
            id,
            body.address(),
            Boolean.TRUE.equals(body.readOnly()),
            body.waitFor());
    return member(id, added, HttpStatus.CREATED);
  }

  /** 200 with the member, or 202 {@code {"done": false}}. */
  @PostMapping("/api/clusters/{id}/nodes/{nodeId}/promote")
  @Operation(
      summary = "Promote a node to a voter",
      description = "Waits for the change, then answers 202 if the wait runs out.")
  @ApiResponse(
      responseCode = "200",
      description = "Promoted: the member.",
      content = @Content(schema = @Schema(implementation = NodeMemberResponse.class)))
  @ApiResponse(
      responseCode = "202",
      description = "The wait ran out: `{\"done\": false}`; the change may still finish.",
      content = @Content(schema = @Schema(implementation = PendingResponse.class)))
  @ApiResponse(
      responseCode = "403",
      description = "`denied`: the certificate has no right to this (with `rightsChanged`).")
  @ApiResponse(responseCode = "404", description = "`not-found`: no such cluster or node.")
  @ApiResponse(
      responseCode = "409",
      description = "`no-certificate`, `certificate-expired`, `conflict`.")
  @ApiResponse(responseCode = "422", description = "`tls-refused`, or `rejected` by the cluster.")
  @ApiResponse(
      responseCode = "423",
      description = "`locked`: unlock first (`unlockWith` names how).")
  @ApiResponse(responseCode = "502", description = "`connection-failed` or `server-error`.")
  @ApiResponse(
      responseCode = "503",
      description = "`retry`: the cluster is busy or between leaders; retryable.")
  @ApiResponse(responseCode = "504", description = "`timeout`: the cluster did not answer in time.")
  ResponseEntity<Object> promote(
      @PathVariable long id, @PathVariable int nodeId, HttpServletRequest request) {
    return member(
        id, nodes.promote(userId(), request.getSession().getId(), id, nodeId), HttpStatus.OK);
  }

  /**
   * 200 {@code {"done": true, "seed": ..}} ({@code seed}: the cluster entry still dials it), or 202
   * {@code {"done": false}}.
   */
  @DeleteMapping("/api/clusters/{id}/nodes/{nodeId}")
  @Operation(
      summary = "Remove a node",
      description =
          "Waits for the change, then answers 202 if the wait runs out. `seed`: the "
              + "cluster entry still dials the removed node.")
  @ApiResponse(
      responseCode = "200",
      description = "Removed: `{\"done\": true, \"seed\": ..}`.",
      content = @Content(schema = @Schema(implementation = NodeRemovedResponse.class)))
  @ApiResponse(
      responseCode = "202",
      description = "The wait ran out: `{\"done\": false}`; the change may still finish.",
      content = @Content(schema = @Schema(implementation = PendingResponse.class)))
  @ApiResponse(
      responseCode = "403",
      description = "`denied`: the certificate has no right to this (with `rightsChanged`).")
  @ApiResponse(responseCode = "404", description = "`not-found`: no such cluster or node.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`no-certificate`, `certificate-expired`, `conflict`, " + "`node-holds-member-list`.")
  @ApiResponse(responseCode = "422", description = "`tls-refused`, or `rejected` by the cluster.")
  @ApiResponse(
      responseCode = "423",
      description = "`locked`: unlock first (`unlockWith` names how).")
  @ApiResponse(responseCode = "502", description = "`connection-failed` or `server-error`.")
  @ApiResponse(
      responseCode = "503",
      description = "`retry`: the cluster is busy or between leaders; retryable.")
  @ApiResponse(responseCode = "504", description = "`timeout`: the cluster did not answer in time.")
  ResponseEntity<Object> remove(
      @PathVariable long id, @PathVariable int nodeId, HttpServletRequest request) {
    ChangeOutcome<Node> removed = nodes.remove(userId(), request.getSession().getId(), id, nodeId);

    if (!removed.isDone()) {
      return pending();
    }

    return ResponseEntity.ok(
        new NodeRemovedResponse(true, nodes.isSeed(id, removed.value().orElseThrow().address())));
  }

  private ResponseEntity<Object> member(
      long clusterId, ChangeOutcome<Node> outcome, HttpStatus status) {
    if (!outcome.isDone()) {
      return pending();
    }

    Node n = outcome.value().orElseThrow();
    return ResponseEntity.status(status)
        .body(
            new NodeMemberResponse(
                n.id(),
                n.address(),
                n.voting(),
                n.readOnly(),
                n.answering(),
                n.health().state(),
                n.healthReportAge().map(d -> d.toMillis()).orElse(null),
                nodes.isSeed(clusterId, n.address())));
  }

  /** The answer of a change whose wait ran out: it may still finish. */
  static ResponseEntity<Object> pending() {
    return ResponseEntity.accepted().body(new PendingResponse(false));
  }

  static long userId() {
    return SessionUser.current()
        .orElseThrow(
            () -> new RefusedException(RefusedException.Reason.STATE, "a signed-in user is needed"))
        .id();
  }
}
