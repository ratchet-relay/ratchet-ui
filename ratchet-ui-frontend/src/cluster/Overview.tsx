import type { UseQueryResult } from "@tanstack/react-query";
import { useState } from "react";
import { Link } from "react-router";
import { ApiProblem } from "../api/problem";
import type { HealthState } from "../api/values";
import { Badge, type BadgeTone } from "../components/Badge/Badge";
import { Button } from "../components/Button/Button";
import { Card } from "../components/Card/Card";
import { describeFailure } from "../components/ErrorState/failure";
import { hosted, NOT_KNOWN, type Read } from "./attention";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { CreateTopic } from "./CreateTopic";
import { count } from "./format";
import { DEGRADED } from "./Groups";
import { NOT_OK } from "./Nodes";
import { DataByGroup, Leadership, NeedsAttention } from "./OverviewCards";
import { PageHead } from "./PageHead";
import { groupPath } from "./paths";
import {
    useAcls,
    useGroups,
    useHealth,
    useSettings,
    useTopics,
    type AclTable,
    type ClusterHealth,
    type ClusterSettings,
    type Group,
    type Me,
    type Topic,
} from "./queries";
import { Refresh } from "./Refresh";
import { mayCreateTopics, mayListTopics, mayRead, NO_TOPICS, viewOf, WITHHELD } from "./rights";

/** The Overview's reads. */
interface OverviewReads {
    health: UseQueryResult<ClusterHealth>;
    groups: UseQueryResult<{ groups: Group[] }>;
    topics: UseQueryResult<{ topics: Topic[] }>;
    acls: UseQueryResult<AclTable>;
    settings: UseQueryResult<ClusterSettings>;
}

/**
 * A cluster at a glance (the canvas's Main): its health and what it holds, what needs attention,
 * who leads the groups and where the data is. Every count and row opens its list, filtered to what
 * it counts; Create topic in the head. The user's rights are in the sidebar's access box.
 */
export function Overview() {
    const { cluster, me } = useClusterView();
    const [creating, setCreating] = useState(false);
    const q: OverviewReads = {
        health: useHealth(cluster.id, mayRead(me, "health")),
        groups: useGroups(cluster.id, mayRead(me, "groups")),
        topics: useTopics(cluster.id, mayListTopics(me)),
        acls: useAcls(cluster.id),
        settings: useSettings(cluster.id, mayRead(me, "settings")),
    };
    const ran = [
        ...(mayRead(me, "health") ? [q.health] : []),
        ...(mayRead(me, "groups") ? [q.groups] : []),
        ...(mayListTopics(me) ? [q.topics] : []),
        ...(mayRead(me, "settings") ? [q.settings] : []),
        q.acls,
    ];
    const base = `/c/${String(cluster.id)}`;
    const reads = {
        nodes: asRead(q.health, mayRead(me, "health"), WITHHELD.health, (h) => h.nodes),
        groups: asRead(q.groups, mayRead(me, "groups"), WITHHELD.groups, (g) => g.groups),
        topics: asRead(q.topics, mayListTopics(me), NO_TOPICS, (t) => t.topics),
        acls: asRead(q.acls, true, "Your certificate cannot read ACL records here.", (a) => a),
        settings: asRead(q.settings, mayRead(me, "settings"), WITHHELD.settings, (s) => s),
    };
    const create = (
        <Button
            variant="primary"
            small
            onClick={() => {
                setCreating(true);
            }}
        >
            Create topic
        </Button>
    );
    return (
        <div className={styles.page}>
            <PageHead
                title="Overview"
                actions={
                    <>
                        <Refresh queries={ran} />
                        {mayCreateTopics(me) && create}
                    </>
                }
            />
            <div className={styles.columns}>
                <Card title="Health">
                    <Stats label="Health" stats={healthStats(base, q, me)} />
                </Card>
                <Card title="Resources">
                    <Stats label="Resources" stats={resourceStats(base, q, me)} />
                </Card>
            </div>
            <NeedsAttention base={base} reads={reads} />
            <div className={styles.columns}>
                <Leadership base={base} nodes={reads.nodes} groups={reads.groups} />
                <DataByGroup
                    base={base}
                    nodes={reads.nodes}
                    groups={reads.groups}
                    topics={reads.topics}
                />
            </div>
            <CreateTopic open={creating} onOpenChange={setCreating} />
        </div>
    );
}

/**
 * A read as the cards take it: its data, why there is none (withheld, denied, failed), or
 * undefined while it loads.
 */
function asRead<T, U>(
    query: UseQueryResult<T>,
    allowed: boolean,
    withheld: string,
    pick: (data: T) => U,
): Read<U> | undefined {
    const denied = query.error instanceof ApiProblem && query.error.is("denied");

    if (!allowed || denied) {
        return { missing: withheld };
    }

    if (query.isError) {
        return { missing: `Couldn't read: ${describeFailure(query.error).title}` };
    }

    return query.isPending ? undefined : { data: pick(query.data) };
}

/**
 * The Health card's rows: the cluster group's state, then how many nodes and data groups are in
 * trouble. A node that is down shows as not OK (its health unknown); red when one is unhealthy.
 */
function healthStats(base: string, q: OverviewReads, me: Me): StatProps[] {
    const states = (h: ClusterHealth) => h.nodes.map((n) => n.health as HealthState);
    const nodes = (h: ClusterHealth) => {
        const notOk = states(h).filter((s) => s !== "ok").length;
        const tone = states(h).includes("unhealthy") ? "danger" : "warning";
        return trouble(notOk, h.nodes.length, tone);
    };
    const data = (g: { groups: Group[] }) => {
        const groups = g.groups.filter((x) => !x.cluster && hosted(x));

        if (groups.length === 0 && g.groups.some((x) => !x.cluster)) {
            return { text: NOT_KNOWN };
        }

        return trouble(groups.filter((x) => x.degraded).length, groups.length, "warning");
    };
    const lacking = (g: { groups: Group[] }) => {
        const n = g.groups.filter((x) => !x.cluster && !hosted(x)).length;
        return n === 0
            ? undefined
            : `${count(n)} not known: the node that answered does not run ${n === 1 ? "it" : "them"}`;
    };
    const cluster = q.groups.data?.groups.find((x) => x.cluster);
    return [
        stat(
            "Cluster group",
            groupPath(base, cluster?.name ?? "cluster"),
            q.groups,
            mayRead(me, "groups"),
            (g) => clusterState(g.groups.find((x) => x.cluster)),
        ),
        stat(
            "Nodes not OK",
            `${base}/nodes?health=${NOT_OK}`,
            q.health,
            mayRead(me, "health"),
            nodes,
        ),
        stat(
            "Degraded data groups",
            `${base}/groups?state=${DEGRADED}`,
            q.groups,
            mayRead(me, "groups"),
            data,
            lacking,
        ),
    ];
}

/**
 * The cluster group's state as a badge: red with no leader (members and settings cannot change),
 * amber when degraded (a voter unhealthy or not reporting), green when OK.
 */
function clusterState(group: Group | undefined): Value {
    if (group === undefined) {
        return { text: "Not listed" };
    }

    if (!hosted(group)) {
        return { text: NOT_KNOWN };
    }

    if (group.leader === null || group.leader === undefined) {
        return { text: "No leader", badge: "danger" };
    }

    return group.degraded
        ? { text: "Degraded", badge: "warning" }
        : { text: "OK", badge: "success" };
}

/** "1 of 5", in the trouble's color when not zero; "None listed" when there are none at all. */
function trouble(part: number, all: number, tone: Tone): Value {
    if (all === 0) {
        return { text: "None listed" };
    }

    return { text: `${count(part)} of ${count(all)}`, tone: part > 0 ? tone : undefined };
}

/** The Resources card's rows: what the cluster holds. */
function resourceStats(base: string, q: OverviewReads, me: Me): StatProps[] {
    const limits = q.settings.data;
    return [
        stat(
            "Nodes",
            `${base}/nodes`,
            q.health,
            mayRead(me, "health"),
            (h) => ({ text: count(h.nodes.length) }),
            (h) => members(h, limits),
        ),
        stat(
            "Groups",
            `${base}/groups`,
            q.groups,
            mayRead(me, "groups"),
            (g) => ({ text: count(g.groups.length) }),
            () => (limits === undefined ? undefined : `Up to ${count(limits.maxGroups)}`),
        ),
        stat(
            "Topics",
            `${base}/topics`,
            q.topics,
            mayListTopics(me),
            (t) => ({ text: count(t.topics.length) }),
            () => "That your certificate can see",
        ),
        stat(
            "ACL records",
            `${base}/acls`,
            q.acls,
            true,
            (a) => ({ text: count(a.rules.length) }),
            (a) => viewOf(a.view).name,
        ),
    ];
}

/**
 * "3 voting · 2 read-only", and the fewest voting members the cluster keeps (removing a node below
 * it is refused) where the settings are readable.
 */
function members(h: ClusterHealth, settings: ClusterSettings | undefined): string {
    const voting = h.nodes.filter((n) => n.voting).length;
    const line = `${count(voting)} voting · ${count(h.nodes.length - voting)} read-only`;
    return settings === undefined
        ? line
        : `${line} · keeps at least ${count(settings.minVoters)} voting`;
}

type Tone = "warning" | "danger";

/** A row's count, and its color when it is trouble; or a state shown as a badge. */
interface Value {
    text: string;
    tone?: Tone;
    /** Show the text as a badge of this tone ("OK" green, "Degraded" amber, "No leader" red). */
    badge?: BadgeTone;
}

/** One counted row: what it counts, the count, and the list it opens. */
interface StatProps {
    label: string;
    /** The list it opens, filtered to what it counts. */
    to: string;
    /** The count as shown; a state when there is none to show. */
    value: Value | { state: "loading" | "withheld" | "failed" };
    /** A line under the label: "3 voting · 2 read-only". */
    note?: string;
}

/** A row's count from its read: withheld when the user may not read it, or the cluster said no. */
function stat<T>(
    label: string,
    to: string,
    query: UseQueryResult<T>,
    allowed: boolean,
    pick: (data: T) => Value,
    note?: (data: T) => string | undefined,
): StatProps {
    const denied = query.error instanceof ApiProblem && query.error.is("denied");

    if (!allowed || denied) {
        return { label, to, value: { state: "withheld" } };
    }

    if (query.isError) {
        return { label, to, value: { state: "failed" } };
    }

    if (query.isPending) {
        return { label, to, value: { state: "loading" } };
    }

    return { label, to, value: pick(query.data), note: note?.(query.data) };
}

/** Counted rows, one under the other, each opening its list. */
function Stats({ label, stats }: { label: string; stats: readonly StatProps[] }) {
    return (
        <ul className={styles.stats} aria-label={label}>
            {stats.map((s) => (
                <li key={s.label}>
                    <Stat {...s} />
                </li>
            ))}
        </ul>
    );
}

const STATES = { loading: "…", withheld: "No access", failed: "Couldn't read" } as const;

const TONES: Record<Tone, string | undefined> = {
    warning: styles.warning,
    danger: styles.danger,
};

/** A count that opens its list; one the user may not read, muted and not a link. */
function Stat({ label, to, value, note }: StatProps) {
    const text = (
        <span className={styles.statText}>
            <span className={styles.statLabel}>{label}</span>
            {note !== undefined && (
                <>
                    {" "}
                    <span className={styles.statNote}>{note}</span>
                </>
            )}
        </span>
    );

    if ("state" in value && value.state === "withheld") {
        return (
            <div className={`${styles.stat} ${styles.statOff}`}>
                {text} <span className={styles.statNote}>{STATES.withheld}</span>
            </div>
        );
    }

    return (
        <Link className={styles.stat} to={to}>
            {text} <StatValue value={value} />
        </Link>
    );
}

function StatValue({ value }: { value: StatProps["value"] }) {
    if ("state" in value) {
        return <span className={styles.statNote}>{STATES[value.state]}</span>;
    }

    if (value.badge !== undefined) {
        return <Badge tone={value.badge}>{value.text}</Badge>;
    }

    const tone = value.tone === undefined ? "" : (TONES[value.tone] ?? "");
    return <span className={`${styles.statValue} ${tone}`}>{value.text}</span>;
}
