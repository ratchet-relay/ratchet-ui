package com.ratchetrelay.ui.node;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.auth.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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
