package com.ratchetrelay.ui.model.issuer;

import com.ratchetrelay.ui.model.cluster.Cluster;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A cluster's issuers as {@code GET /api/clusters/{id}/issuer} shows them: the active one, the one
 * waiting for a signed chain, and what the active one warns about.
 */
public final class IssuerStatus {

    private final Cluster cluster;
    private final Issuer active;
    private final Issuer waiting;
    private final List<String> warnings;

    /**
     * @param cluster the cluster
     * @param active the active issuer, or null
     * @param waiting the waiting issuer, or null
     * @param warnings what the active one warns about (no name constraint, its end near or past)
     */
    public IssuerStatus(Cluster cluster, Issuer active, Issuer waiting, List<String> warnings) {
        this.cluster = Objects.requireNonNull(cluster, "cluster");
        this.active = active;
        this.waiting = waiting;
        this.warnings = List.copyOf(warnings);
    }

    /**
     * @return the cluster
     */
    public Cluster cluster() {
        return cluster;
    }

    /**
     * @return the active issuer, if any
     */
    public Optional<Issuer> active() {
        return Optional.ofNullable(active);
    }

    /**
     * @return the issuer waiting for a signed chain, if any
     */
    public Optional<Issuer> waiting() {
        return Optional.ofNullable(waiting);
    }

    /**
     * @return what the active issuer warns about
     */
    public List<String> warnings() {
        return warnings;
    }

    @Override
    public String toString() {
        return "IssuerStatus{cluster " + cluster.id() + ", " + active + ", " + waiting + "}";
    }
}
