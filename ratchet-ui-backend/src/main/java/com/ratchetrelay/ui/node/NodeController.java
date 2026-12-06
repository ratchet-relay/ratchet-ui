package com.ratchetrelay.ui.node;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.auth.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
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

    private final ClusterNodes nodes;

    NodeController(ClusterNodes nodes) {
        this.nodes = nodes;
    }

    @GetMapping("/api/clusters/{id}/nodes")
    NodesResponse nodes(@PathVariable long id, HttpServletRequest request) {
        return new NodesResponse(
                NodeResponse.of(nodes.nodes(userId(), request.getSession().getId(), id)));
    }

    @GetMapping("/api/clusters/{id}/health")
    HealthResponse health(@PathVariable long id, HttpServletRequest request) {
        ClusterHealthView h = nodes.health(userId(), request.getSession().getId(), id);
        return new HealthResponse(h.worst(), NodeResponse.of(h.nodes()));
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
            @PathVariable long id, @RequestBody AddRequest body, HttpServletRequest request) {
        ChangeOutcome<NodeView> added =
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
        ChangeOutcome<NodeView> removed =
                nodes.remove(userId(), request.getSession().getId(), id, nodeId);

        if (!removed.isDone()) {
            return pending();
        }

        return ResponseEntity.ok(
                new RemovedResponse(
                        true, nodes.isSeed(id, removed.value().orElseThrow().address())));
    }

    private ResponseEntity<Object> member(
            long clusterId, ChangeOutcome<NodeView> outcome, HttpStatus status) {
        if (!outcome.isDone()) {
            return pending();
        }

        NodeView n = outcome.value().orElseThrow();
        return ResponseEntity.status(status)
                .body(
                        new MemberResponse(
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

    /**
     * One node.
     *
     * @param id its id
     * @param address its address, {@code host:port}
     * @param voting whether it votes
     * @param readOnly whether it is read-only
     * @param answering whether it answered the list
     * @param health its last reported state
     * @param healthReportAgeMs that report's age in milliseconds, null when none came yet
     */
    record NodeResponse(
            int id,
            String address,
            boolean voting,
            boolean readOnly,
            boolean answering,
            String health,
            Long healthReportAgeMs) {

        static List<NodeResponse> of(List<NodeView> views) {
            List<NodeResponse> out = new ArrayList<>();

            for (NodeView n : views) {
                out.add(
                        new NodeResponse(
                                n.id(),
                                n.address(),
                                n.voting(),
                                n.readOnly(),
                                n.answering(),
                                n.health().state(),
                                n.healthReportAge().map(d -> d.toMillis()).orElse(null)));
            }

            return out;
        }
    }

    /**
     * The node list.
     *
     * @param nodes the nodes, in the server's order
     */
    record NodesResponse(List<NodeResponse> nodes) {}

    /**
     * A node to add.
     *
     * @param address host:port, as in its certificate
     * @param readOnly true for a member that never votes
     * @param waitFor MEMBER (the default) or VOTER
     */
    record AddRequest(String address, Boolean readOnly, String waitFor) {}

    /**
     * A member after a change.
     *
     * @param id its id
     * @param address its address
     * @param voting whether it votes
     * @param readOnly whether it never votes
     * @param answering whether it answered the call
     * @param health its health state
     * @param healthReportAgeMs the age of its last health report
     * @param seed whether the cluster entry dials it (a membership change does not change the
     *     entry's node list)
     */
    record MemberResponse(
            int id,
            String address,
            boolean voting,
            boolean readOnly,
            boolean answering,
            String health,
            Long healthReportAgeMs,
            boolean seed) {}

    /**
     * After a removal.
     *
     * @param done true
     * @param seed whether the cluster entry still dials the removed node
     */
    record RemovedResponse(boolean done, boolean seed) {}

    /**
     * A change whose wait ran out.
     *
     * @param done false
     */
    record PendingResponse(boolean done) {}

    /**
     * The cluster's health.
     *
     * @param worst the worst node state
     * @param nodes the nodes
     */
    record HealthResponse(String worst, List<NodeResponse> nodes) {}

    /**
     * One node's own health.
     *
     * @param state its state
     * @param reasons the reasons it gave
     * @param unknownReasonBits reason bits the UI does not know
     */
    record NodeHealthResponse(String state, List<String> reasons, long unknownReasonBits) {

        static NodeHealthResponse of(NodeHealthView h) {
            return new NodeHealthResponse(h.state(), h.reasons(), h.unknownReasonBits());
        }
    }
}
