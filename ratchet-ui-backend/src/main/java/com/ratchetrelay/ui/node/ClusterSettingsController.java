package com.ratchetrelay.ui.node;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/clusters/{id}/settings}: the cluster-wide settings. Not audited (a view). */
@RestController
public class ClusterSettingsController {

    private final ClusterNodes nodes;

    ClusterSettingsController(ClusterNodes nodes) {
        this.nodes = nodes;
    }

    @GetMapping("/api/clusters/{id}/settings")
    SettingsResponse settings(@PathVariable long id, HttpServletRequest request) {
        ClusterSettingsView s =
                nodes.settings(NodeController.userId(), request.getSession().getId(), id);
        return new SettingsResponse(
                s.maxFrameBytes(), s.maxInflightAppends(), s.minVoters(), s.maxGroups());
    }

    /**
     * The cluster-wide settings.
     *
     * @param maxFrameBytes the largest frame, in bytes
     * @param maxInflightAppends appends in flight per follower
     * @param minVoters the fewest voters the cluster keeps
     * @param maxGroups the most data groups
     */
    record SettingsResponse(
            long maxFrameBytes, int maxInflightAppends, int minVoters, int maxGroups) {}
}
