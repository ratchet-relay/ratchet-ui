package com.ratchetrelay.ui.node;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/clusters/{id}/groups}. Not audited (a view). */
@RestController
public class GroupController {

    private final ClusterNodes nodes;

    GroupController(ClusterNodes nodes) {
        this.nodes = nodes;
    }

    @GetMapping("/api/clusters/{id}/groups")
    GroupsResponse groups(@PathVariable long id, HttpServletRequest request) {
        List<GroupResponse> out = new ArrayList<>();

        for (GroupView g :
                nodes.groups(NodeController.userId(), request.getSession().getId(), id)) {
            out.add(
                    new GroupResponse(
                            g.name(),
                            g.clusterGroup(),
                            g.defaultGroup(),
                            g.leader().orElse(null),
                            g.members(),
                            g.voters(),
                            g.learners(),
                            g.topicCount(),
                            g.txlogBytes(),
                            g.zoneFilter().orElse(null),
                            g.tagFilters(),
                            g.degraded(),
                            g.hostedByAnsweringNode(),
                            g.transferRunning()));
        }

        return new GroupsResponse(out);
    }

    /** 200 {@code {"leader": id}}, or 202 {@code {"done": false}}. */
    @PostMapping("/api/clusters/{id}/groups/{name}/leader")
    ResponseEntity<Object> transferLeader(
            @PathVariable long id,
            @PathVariable String name,
            @RequestBody(required = false) TransferRequest body,
            HttpServletRequest request) {
        ChangeOutcome<Integer> moved =
                nodes.transferLeader(
                        NodeController.userId(),
                        request.getSession().getId(),
                        id,
                        name,
                        body == null ? null : body.to());

        if (!moved.isDone()) {
            return NodeController.pending();
        }

        return ResponseEntity.ok(new LeaderResponse(moved.value().orElseThrow()));
    }

    /**
     * A leader transfer.
     *
     * @param to the node to lead the group; null to let the leader pick
     */
    record TransferRequest(Integer to) {}

    /**
     * After a leader transfer.
     *
     * @param leader the new leader's node id
     */
    record LeaderResponse(int leader) {}

    /**
     * The data groups.
     *
     * @param groups the cluster group, the default group, then the rest
     */
    record GroupsResponse(List<GroupResponse> groups) {}

    /**
     * One data group.
     *
     * @param name its name
     * @param cluster whether it is the cluster group
     * @param defaultGroup whether it is the default data group ({@code default} in JSON)
     * @param leader the leader's node id, null while it has none
     * @param members the members' node ids
     * @param voters the voters' node ids
     * @param learners the learners' node ids
     * @param topicCount how many topics it holds
     * @param txlogBytes the size of its transaction log
     * @param zoneFilter its zone, or null
     * @param tagFilters the tags its members must have
     * @param degraded whether it has fewer members than it wants
     * @param hostedByAnsweringNode whether the node that answered hosts it
     * @param transferRunning whether a leader transfer is running
     */
    record GroupResponse(
            String name,
            boolean cluster,
            @JsonProperty("default") boolean defaultGroup,
            Integer leader,
            List<Integer> members,
            List<Integer> voters,
            List<Integer> learners,
            long topicCount,
            long txlogBytes,
            String zoneFilter,
            List<String> tagFilters,
            boolean degraded,
            boolean hostedByAnsweringNode,
            boolean transferRunning) {}
}
