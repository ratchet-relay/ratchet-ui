import type { BadgeTone } from "../components/Badge/Badge";
import type { HealthReason, HealthState } from "../api/values";
import type { ClusterDetail } from "../clusters/queries";
import type { NodeInfo } from "./queries";

/** Each state for people, its badge's tone, and its place when sorted: the worst first. */
const HEALTH: Record<HealthState, { name: string; tone: BadgeTone; rank: number }> = {
    unhealthy: { name: "Unhealthy", tone: "danger", rank: 0 },
    degraded: { name: "Degraded", tone: "warning", rank: 1 },
    unknown: { name: "Unknown", tone: "neutral", rank: 2 },
    ok: { name: "OK", tone: "success", rank: 3 },
};

/** A health state for people, and its badge's tone; a state this UI does not know is Unknown. */
export function healthOf(state: string): { name: string; tone: BadgeTone; rank: number } {
    return state in HEALTH ? HEALTH[state as HealthState] : HEALTH.unknown;
}

const REASONS: Record<HealthReason, string> = {
    extensionMissing: "An extension a topic enables is not loaded on this node.",
    applyStopped: "The node stopped applying for an extension.",
    groupNotOpen:
        "A data group this node is a member of is not open on it: its copy is closed, lost or held out.",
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

const SPANS = [
    [24 * 60 * 60 * 1000, "day"],
    [60 * 60 * 1000, "hour"],
    [60 * 1000, "minute"],
    [1000, "second"],
] as const;

/**
 * A topic's retention for people: "Server default" (null), "Forever" (-1), else the largest whole
 * unit: "7 days", "36 hours", "90 seconds".
 */
export function retention(ms: number | null | undefined): string {
    if (ms === null || ms === undefined) {
        return "Server default";
    }

    if (ms < 0) {
        return "Forever";
    }

    for (const [span, unit] of SPANS) {
        if (ms >= span && ms % span === 0) {
            const n = ms / span;
            return `${count(n)} ${unit}${n === 1 ? "" : "s"}`;
        }
    }

    return `${count(ms)} ms`;
}

/** The bytes of a base64 value. */
export function fromBase64(value: string): Uint8Array<ArrayBuffer> {
    const text = atob(value);
    const bytes = new Uint8Array(text.length);

    for (let i = 0; i < text.length; i++) {
        bytes[i] = text.charCodeAt(i);
    }

    return bytes;
}

/**
 * Bytes as a hex dump, 16 a line: the offset, the bytes in two groups of eight, and the printable
 * ASCII ones ("." for the rest), as `hexdump -C` prints them.
 */
export function hexDump(bytes: Uint8Array): string {
    const lines: string[] = [];

    for (let at = 0; at < bytes.length; at += 16) {
        const line = [...bytes.subarray(at, at + 16)];
        const hex = line.map((b) => b.toString(16).padStart(2, "0"));
        const left = hex.slice(0, 8).join(" ").padEnd(23);
        const right = hex.slice(8).join(" ").padEnd(23);
        const text = line.map((b) => (b >= 0x20 && b < 0x7f ? String.fromCharCode(b) : "."));
        const offset = at.toString(16).padStart(8, "0");
        lines.push(`${offset}  ${left}  ${right}  |${text.join("")}|`);
    }

    return lines.join("\n");
}
