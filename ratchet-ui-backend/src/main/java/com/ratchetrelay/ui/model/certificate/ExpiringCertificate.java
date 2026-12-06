package com.ratchetrelay.ui.model.certificate;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/** A user's certificate for a cluster that expires soon or has expired (the pending indicator). */
public final class ExpiringCertificate {

    private final long clusterId;
    private final String clusterName;
    private final String spiffeId;
    private final Instant notAfter;

    /**
     * @param clusterId the cluster
     * @param clusterName the cluster's name
     * @param spiffeId the certificate's SPIFFE ID
     * @param notAfter the end of its validity
     */
    public ExpiringCertificate(
            long clusterId, String clusterName, String spiffeId, Instant notAfter) {
        this.clusterId = clusterId;
        this.clusterName = Objects.requireNonNull(clusterName, "clusterName");
        this.spiffeId = Objects.requireNonNull(spiffeId, "spiffeId");
        this.notAfter = Objects.requireNonNull(notAfter, "notAfter");
    }

    /**
     * @return the cluster
     */
    public long clusterId() {
        return clusterId;
    }

    /**
     * @return the cluster's name
     */
    public String clusterName() {
        return clusterName;
    }

    /**
     * @return the certificate's SPIFFE ID
     */
    public String spiffeId() {
        return spiffeId;
    }

    /**
     * @return the end of its validity
     */
    public Instant notAfter() {
        return notAfter;
    }

    /**
     * @param now now
     * @return whether the end of its validity is not after now
     */
    public boolean expired(Instant now) {
        return !notAfter.isAfter(now);
    }

    /**
     * @param now now
     * @return the whole days left, rounded down: 0 on the last day and once expired
     */
    public long daysLeft(Instant now) {
        return expired(now) ? 0 : Duration.between(now, notAfter).toDays();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ExpiringCertificate c
                && c.clusterId == clusterId
                && c.clusterName.equals(clusterName)
                && c.spiffeId.equals(spiffeId)
                && c.notAfter.equals(notAfter);
    }

    @Override
    public int hashCode() {
        return Objects.hash(clusterId, clusterName, spiffeId, notAfter);
    }

    @Override
    public String toString() {
        return "ExpiringCertificate{cluster "
                + clusterId
                + " ("
                + clusterName
                + "), "
                + spiffeId
                + ", not after "
                + notAfter
                + "}";
    }
}
