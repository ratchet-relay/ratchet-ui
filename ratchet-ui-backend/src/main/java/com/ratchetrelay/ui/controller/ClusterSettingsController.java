package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.node.ClusterSettingListResponse;
import com.ratchetrelay.ui.dto.node.ClusterSettingRequest;
import com.ratchetrelay.ui.dto.node.ClusterSettingResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.cluster.ChangeOutcome;
import com.ratchetrelay.ui.model.node.ClusterSettingValues;
import com.ratchetrelay.ui.service.ClusterNodeService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/clusters/{id}/settings}: the cluster-wide settings. Not audited (a view). */
@RestController
public class ClusterSettingsController {

    private final ClusterNodeService nodes;

    ClusterSettingsController(ClusterNodeService nodes) {
        this.nodes = nodes;
    }

    @GetMapping("/api/clusters/{id}/settings")
    ClusterSettingListResponse settings(@PathVariable long id, HttpServletRequest request) {
        ClusterSettingValues s =
                nodes.settings(NodeController.userId(), request.getSession().getId(), id);
        return new ClusterSettingListResponse(
                s.maxFrameBytes(), s.maxInflightAppends(), s.minVoters(), s.maxGroups());
    }

    /**
     * Sets one setting: 200 {@code {"restartRequired": ..}}, or 202 {@code {"done": false}}. One
     * per request: each is its own replicated change.
     */
    @PutMapping("/api/clusters/{id}/settings/{name}")
    ResponseEntity<Object> set(
            @PathVariable long id,
            @PathVariable String name,
            @RequestBody ClusterSettingRequest body,
            HttpServletRequest request) {
        if (body.value() == null) {
            throw new RefusedException(RefusedException.Reason.INVALID, "value is needed");
        }

        ChangeOutcome<Boolean> set =
                nodes.setSetting(
                        NodeController.userId(),
                        request.getSession().getId(),
                        id,
                        name,
                        body.value());

        if (!set.isDone()) {
            return NodeController.pending();
        }

        return ResponseEntity.ok(new ClusterSettingResponse(set.value().orElseThrow()));
    }
}
