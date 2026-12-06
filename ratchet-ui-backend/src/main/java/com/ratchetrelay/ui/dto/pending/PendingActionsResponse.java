package com.ratchetrelay.ui.dto.pending;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.ratchetrelay.ui.model.pending.PendingActions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code GET /api/pending}: what waits on the signed-in user (u4.md section 6).
 *
 * @param total registrations and clusters, added up
 * @param registrations users waiting for approval; left out for a user who is not a UI admin
 * @param rightsChanged clusters where the session's rights shrank since {@code /me} last answered
 *     there
 * @param pendingClusters the user's own pending clusters waiting on a signed chain; left out for a
 *     user who is not a UI admin
 */
public record PendingActionsResponse(
        int total,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer registrations,
        List<RightsChangedBody> rightsChanged,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<PendingClusterResponse> pendingClusters) {

    /**
     * One cluster where the rights shrank.
     *
     * @param clusterId the cluster
     * @param cluster its name
     * @param at when the loss was found
     */
    public record RightsChangedBody(long clusterId, String cluster, Instant at) {}

    /**
     * @param pending the pending actions
     * @return the response
     */
    public static PendingActionsResponse of(PendingActions pending) {
        List<RightsChangedBody> changed = new ArrayList<>();

        for (PendingActions.ChangedCluster c : pending.rightsChanged()) {
            changed.add(
                    new RightsChangedBody(
                            c.change().clusterId(), c.clusterName(), c.change().at()));
        }

        List<PendingClusterResponse> clusters = null;

        if (pending.pendingClusters().isPresent()) {
            clusters = new ArrayList<>();

            for (PendingActions.PendingCluster c : pending.pendingClusters().get()) {
                clusters.add(
                        new PendingClusterResponse(
                                c.clusterId(), c.clusterName(), c.waitingSince()));
            }
        }

        return new PendingActionsResponse(
                pending.total(),
                pending.registrations().isPresent() ? pending.registrations().getAsInt() : null,
                changed,
                clusters);
    }
}
