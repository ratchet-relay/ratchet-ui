package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.node.GroupListResponse;
import com.ratchetrelay.ui.dto.node.GroupResponse;
import com.ratchetrelay.ui.dto.node.LeaderResponse;
import com.ratchetrelay.ui.dto.node.LeaderTransferRequest;
import com.ratchetrelay.ui.model.cluster.ChangeOutcome;
import com.ratchetrelay.ui.model.node.DataGroup;
import com.ratchetrelay.ui.service.ClusterNodeService;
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

    private final ClusterNodeService nodes;

    GroupController(ClusterNodeService nodes) {
        this.nodes = nodes;
    }

    @GetMapping("/api/clusters/{id}/groups")
    GroupListResponse groups(@PathVariable long id, HttpServletRequest request) {
        List<GroupResponse> out = new ArrayList<>();

        for (DataGroup g :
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

        return new GroupListResponse(out);
    }

    /** 200 {@code {"leader": id}}, or 202 {@code {"done": false}}. */
    @PostMapping("/api/clusters/{id}/groups/{name}/leader")
    ResponseEntity<Object> transferLeader(
            @PathVariable long id,
            @PathVariable String name,
            @RequestBody(required = false) LeaderTransferRequest body,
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
}
