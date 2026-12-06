package com.ratchetrelay.ui.node;

import com.ratchetrelay.ui.api.RefusedException;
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
     * Sets one setting: 200 {@code {"restartRequired": ..}}, or 202 {@code {"done": false}}. One
     * per request: each is its own replicated change.
     */
    @PutMapping("/api/clusters/{id}/settings/{name}")
    ResponseEntity<Object> set(
            @PathVariable long id,
            @PathVariable String name,
            @RequestBody SetRequest body,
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

        return ResponseEntity.ok(new SetResponse(set.value().orElseThrow()));
    }

    /**
     * A setting's new value.
     *
     * @param value the value
     */
    record SetRequest(Long value) {}

    /**
     * After a setting change.
     *
     * @param restartRequired whether the nodes need a restart to use it
     */
    record SetResponse(boolean restartRequired) {}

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
