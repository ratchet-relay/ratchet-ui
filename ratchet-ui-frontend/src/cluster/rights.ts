import type { AclView } from "../api/values";
import type { Me, Topic } from "./queries";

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

/**
 * Whether to list topics: the cluster shows a certificate only the topics it may publish to,
 * consume or administer, so with no topic right at all there is nothing to list. Read anyway where
 * the rights are unknown.
 */
export function mayListTopics(me: Me): boolean {
    const { topicAdmin, publish, consume } = me.can;
    return !me.rightsKnown || topicAdmin.length + publish.length + consume.length > 0;
}

/**
 * Whether to offer Create topic: admin on `*` or any topic admin pattern (the server checks the
 * name). Offered where the rights are unknown, and the cluster's answer decides.
 */
export function mayCreateTopics(me: Me): boolean {
    return !me.rightsKnown || me.can.topicAdmin.length > 0;
}

/** Whether to offer a topic's changes (its settings, extensions and drop): admin on it. */
export function mayAdminister(me: Me, topic: Topic): boolean {
    return !me.rightsKnown || topic.can.admin;
}

/** The quiet line of the topic pages for a certificate with no topic right. */
export const NO_TOPICS = "Your certificate has no rights on any topic here.";

/** The quiet line where the cluster refused to list the ACL records. */
export const NO_ACLS = "Your certificate cannot read ACL records here.";

const VIEWS: Record<AclView, { name: string; about: string }> = {
    all: { name: "All records", about: "Admin on *: every record in the table." },
    scoped: {
        name: "Records your topics cover",
        about: "As a topic admin: the records your topic patterns cover.",
    },
    own: { name: "Only your own records", about: "The records that name your certificate." },
};

/** Which records the user sees (`AclTableResponse.view`), for people; an unknown view as "Own". */
export function viewOf(view: string): { name: string; about: string } {
    return view in VIEWS ? VIEWS[view as AclView] : VIEWS.own;
}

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
