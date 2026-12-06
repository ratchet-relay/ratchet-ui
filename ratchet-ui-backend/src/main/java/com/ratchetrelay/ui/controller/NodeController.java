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
public class NodeController {

    private final ClusterNodeService nodes;

    NodeController(ClusterNodeService nodes) {
        this.nodes = nodes;
    }

    @GetMapping("/api/clusters/{id}/nodes")
    NodeListResponse nodes(@PathVariable long id, HttpServletRequest request) {
        return new NodeListResponse(
                NodeResponse.of(nodes.nodes(userId(), request.getSession().getId(), id)));
    }

    @GetMapping("/api/clusters/{id}/health")
    ClusterHealthResponse health(@PathVariable long id, HttpServletRequest request) {
        ClusterHealthStatus h = nodes.health(userId(), request.getSession().getId(), id);
        return new ClusterHealthResponse(h.worst(), NodeResponse.of(h.nodes()));
    }

    @GetMapping("/api/clusters/{id}/nodes/{nodeId}/health")
    NodeHealthResponse nodeHealth(
            @PathVariable long id, @PathVariable int nodeId, HttpServletRequest request) {
        return NodeHealthResponse.of(
                nodes.nodeHealth(userId(), request.getSession().getId(), id, nodeId));
    }

    /** 201 with the new member, or 202 {@code {"done": false}} when the wait ran out. */
    @PostMapping("/api/clusters/{id}/nodes")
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
    ResponseEntity<Object> promote(
            @PathVariable long id, @PathVariable int nodeId, HttpServletRequest request) {
        return member(
                id,
                nodes.promote(userId(), request.getSession().getId(), id, nodeId),
                HttpStatus.OK);
    }

    /**
     * 200 {@code {"done": true, "seed": ..}} ({@code seed}: the cluster entry still dials it), or
     * 202 {@code {"done": false}}.
     */
    @DeleteMapping("/api/clusters/{id}/nodes/{nodeId}")
    ResponseEntity<Object> remove(
            @PathVariable long id, @PathVariable int nodeId, HttpServletRequest request) {
        ChangeOutcome<Node> removed =
                nodes.remove(userId(), request.getSession().getId(), id, nodeId);

        if (!removed.isDone()) {
            return pending();
        }

        return ResponseEntity.ok(
                new NodeRemovedResponse(
                        true, nodes.isSeed(id, removed.value().orElseThrow().address())));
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
                .orElseThrow(() ->
                        new RefusedException(
                                RefusedException.Reason.STATE, "a signed-in user is needed"))
                .id();
    }
}
