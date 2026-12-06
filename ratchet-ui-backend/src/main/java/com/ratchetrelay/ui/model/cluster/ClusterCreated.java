package com.ratchetrelay.ui.model.cluster;

import com.ratchetrelay.ui.model.certificate.StoredUpload;
import java.util.Objects;

/**
 * A cluster just added, with the adder's certificate for it and the rights that proved admin on
 * {@code *}.
 */
public final class ClusterCreated {

    private final Cluster cluster;
    private final StoredUpload certificate;

    /**
     * @param cluster the cluster, saved
     * @param certificate the adder's certificate and rights
     */
    public ClusterCreated(Cluster cluster, StoredUpload certificate) {
        this.cluster = Objects.requireNonNull(cluster, "cluster");
        this.certificate = Objects.requireNonNull(certificate, "certificate");
    }

    /**
     * @return the cluster
     */
    public Cluster cluster() {
        return cluster;
    }

    /**
     * @return the adder's certificate and rights
     */
    public StoredUpload certificate() {
        return certificate;
    }

    @Override
    public String toString() {
        return "ClusterCreated{" + cluster + "}";
    }
}
