import type { BadgeTone } from "../components/Badge/Badge";
import type { HealthReason, HealthState } from "../api/values";
import type { ClusterDetail } from "../clusters/queries";
import type { NodeInfo } from "./queries";

const HEALTH: Record<HealthState, { name: string; tone: BadgeTone }> = {
    OK: { name: "OK", tone: "success" },
    DEGRADED: { name: "Degraded", tone: "warning" },
    UNHEALTHY: { name: "Unhealthy", tone: "danger" },
    UNKNOWN: { name: "Unknown", tone: "neutral" },
};

/** A health state for people, and its badge's tone; a state this UI does not know is Unknown. */
export function healthOf(state: string): { name: string; tone: BadgeTone } {
    return state in HEALTH ? HEALTH[state as HealthState] : HEALTH.UNKNOWN;
}

const REASONS: Record<HealthReason, string> = {
    EXTENSION_MISSING: "An extension a topic enables is not loaded on this node.",
    APPLY_STOPPED: "The node stopped applying for an extension.",
};

/** Why a node is not OK, as a sentence; a reason this UI does not know by its name. */
export function reasonText(reason: string): string {
    return reason in REASONS ? REASONS[reason as HealthReason] : reason;
}

/** The age of a node's last health report: "2 s", "3 min", "2 h"; none yet when null. */
export function reportAge(ms: number | null | undefined): string {
    if (ms === null || ms === undefined) {
        return "None yet";
    }

    const seconds = Math.round(ms / 1000);

    if (seconds < 60) {
        return `${String(seconds)} s`;
    }

    const minutes = Math.round(seconds / 60);
    return minutes < 60 ? `${String(minutes)} min` : `${String(Math.round(minutes / 60))} h`;
}

const UNITS = ["KB", "MB", "GB", "TB"] as const;

/** A size for people: "312 bytes", "640 KB", "1.8 GB" (powers of 1024, one decimal under 10). */
export function size(bytes: number): string {
    if (bytes < 1024) {
        return bytes === 1 ? "1 byte" : `${bytes.toLocaleString("en-US")} bytes`;
    }

    let amount = bytes / 1024;
    let unit = 0;

    while (amount >= 1024 && unit < UNITS.length - 1) {
        amount /= 1024;
        unit += 1;
    }

    const shown = amount < 10 && !Number.isInteger(amount) ? amount.toFixed(1) : Math.round(amount);
    return `${String(shown)} ${UNITS[unit] ?? "TB"}`;
}

/** A count for people: "18,402,331". */
export function count(n: number): string {
    return n.toLocaleString("en-US");
}

/**
 * Whether a node is one of the addresses the UI dials for the cluster (its seeds), directly or
 * through the address map.
 */
export function isSeed(node: NodeInfo, cluster: ClusterDetail): boolean {
    const mapped = cluster.addressMap.find((m) => m.from === node.address)?.to;
    return cluster.nodes.some((seed) => seed === node.address || seed === mapped);
}

/**
 * A node by its address, the name operators know it by: the server's ids are long random numbers.
 * "Node <id>" only when the list at hand does not hold it.
 */
export function nodeName(id: number, nodes: readonly NodeInfo[]): string {
    return nodes.find((n) => n.id === id)?.address ?? `Node ${String(id)}`;
}
