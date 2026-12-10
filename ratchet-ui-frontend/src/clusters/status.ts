import type { ClusterMode, ClusterState } from "../api/values";
import type { ClusterItem } from "./queries";

/**
 * Where the user stands with a cluster, from the UI's own store (`f1.md` section 16, points 1 and
 * 3): no "expires soon": a certificate is valid until its date, or expired.
 */
export type Access =
    /** An issued cluster its creator has not finished. */
    | { kind: "pending" }
    /** No certificate of theirs there. */
    | { kind: "notConnected" }
    | { kind: "connected"; notAfter: string }
    | { kind: "expired"; notAfter: string };

/** Where the user stands with a cluster of the list. */
export function accessOf(cluster: ClusterItem): Access {
    if ((cluster.state as ClusterState) === "pending") {
        return { kind: "pending" };
    }

    const certificate = cluster.certificate ?? null;

    if (certificate === null) {
        return { kind: "notConnected" };
    }

    return certificate.expired
        ? { kind: "expired", notAfter: certificate.notAfter }
        : { kind: "connected", notAfter: certificate.notAfter };
}

/** The clusters the user has a certificate for, expired ones included: the switcher's list. */
export function mine(clusters: readonly ClusterItem[]): ClusterItem[] {
    return clusters.filter((c) => (c.certificate ?? null) !== null);
}

/** A mode for people: "Uploaded" or "Issued". */
export function modeName(mode: string): string {
    return (mode as ClusterMode) === "issued" ? "Issued" : "Uploaded";
}

/** Whether the UI issues the cluster's certificates: users enroll there rather than upload. */
export function isIssued(mode: string): boolean {
    return (mode as ClusterMode) === "issued";
}

/** The trust domain of a SPIFFE ID or pattern: `spiffe://example.org/node/*` is `example.org`. */
export function trustDomainOf(spiffeId: string): string {
    const rest = spiffeId.replace(/^spiffe:\/\//, "");
    const slash = rest.indexOf("/");
    return slash < 0 ? rest : rest.slice(0, slash);
}
