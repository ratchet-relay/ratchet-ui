package com.ratchetrelay.ui.dto.pending;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.ratchetrelay.ui.model.certificate.ExpiringCertificate;
import com.ratchetrelay.ui.model.pending.PendingActions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code GET /api/pending}: what waits on the signed-in user (u4.md section 6).
 *
 * @param total registrations, certificates and clusters, added up
 * @param registrations users waiting for approval; left out for a user who is not a UI admin
 * @param certificates the user's certificates expiring within {@code cert.expiry-warning-days} or
 *     expired, soonest first
 * @param rightsChanged clusters where the session's rights shrank since {@code /me} last answered
 *     there
 */
public record PendingActionsResponse(
        int total,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer registrations,
        List<CertificateBody> certificates,
        List<RightsChangedBody> rightsChanged) {

    /**
     * One certificate.
     *
     * @param clusterId the cluster
     * @param cluster its name
     * @param spiffeId the certificate's SPIFFE ID
     * @param notAfter the end of its validity
     * @param daysLeft whole days left, rounded down; 0 on the last day and once expired
     * @param expired whether it has expired
     */
    public record CertificateBody(
            long clusterId,
            String cluster,
            String spiffeId,
            Instant notAfter,
            long daysLeft,
            boolean expired) {}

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
        Instant now = pending.checkedAt();
        List<CertificateBody> certificates = new ArrayList<>();

        for (ExpiringCertificate c : pending.certificates()) {
            certificates.add(
                    new CertificateBody(
                            c.clusterId(),
                            c.clusterName(),
                            c.spiffeId(),
                            c.notAfter(),
                            c.daysLeft(now),
                            c.expired(now)));
        }

        List<RightsChangedBody> changed = new ArrayList<>();

        for (PendingActions.ChangedCluster c : pending.rightsChanged()) {
            changed.add(
                    new RightsChangedBody(
                            c.change().clusterId(), c.clusterName(), c.change().at()));
        }

        return new PendingActionsResponse(
                pending.total(),
                pending.registrations().isPresent() ? pending.registrations().getAsInt() : null,
                certificates,
                changed);
    }
}
