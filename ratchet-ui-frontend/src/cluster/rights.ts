import type { Me } from "./queries";

/** The cluster-wide reads `/me`'s `can` answers for: monitor or admin on `*` (`u4.md` section 3). */
export type ClusterRead = "nodes" | "health" | "groups" | "settings";

/**
 * Whether to read a page's data. Where the cluster could not say the rights (`rightsKnown` false,
 * an older server) `can` is all false: then the page reads anyway and the cluster's answer decides.
 */
export function mayRead(me: Me, what: ClusterRead): boolean {
    return !me.rightsKnown || me.can[what];
}

/** The quiet line of a section the certificate may not read (`f1.md` section 17). */
export const WITHHELD: Record<ClusterRead, string> = {
    nodes: "Your certificate cannot read nodes here.",
    health: "Your certificate cannot read the cluster's health here.",
    groups: "Your certificate cannot read data groups here.",
    settings: "Your certificate cannot read the cluster settings here.",
};

/** The rights in one line, as the access box and the Your rights card say them. */
export function rightsLine(me: Me): string {
    if (!me.rightsKnown) {
        return "Rights unknown: this cluster does not list them";
    }

    if (me.admin) {
        return "Admin on *";
    }

    const parts: string[] = [];

    if (me.monitor) {
        parts.push("Monitor");
    }

    const topics = topicPatterns(me);

    if (topics.length > 0) {
        parts.push(`Topics: ${topics.join(", ")}`);
    }

    return parts.length === 0 ? "Your certificate has no rights here" : parts.join(" · ");
}

/** The topic patterns any right names, each once, in the order first named. */
function topicPatterns(me: Me): string[] {
    return [...new Set([...me.topicAdmin, ...me.publish, ...me.consume])];
}
