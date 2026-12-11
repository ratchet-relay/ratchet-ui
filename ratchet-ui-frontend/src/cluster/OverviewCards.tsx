import type { ReactNode } from "react";
import { Link } from "react-router";
import type { HealthState } from "../api/values";
import { Badge } from "../components/Badge/Badge";
import { Card } from "../components/Card/Card";
import {
    attention,
    countKnown,
    hosted,
    plural,
    type Finding,
    type Read,
    type Reads,
    type TopicReads,
} from "./attention";
import styles from "./cluster.module.css";
import { count, healthOf, size } from "./format";
import { groupPath, nodePath } from "./paths";
import type { Group, NodeInfo, Topic } from "./queries";
import { Shares, type Part } from "./Shares";

/** The Overview's reads, each undefined while it loads. */
type Loading<T> = { [K in keyof T]: T[K] | undefined };

/**
 * What needs attention on the cluster, warnings first, each with the list to act on it in; under
 * them, what was checked, what could not be and why, and what had nothing in it, so "nothing
 * found" never reads as "nothing checked".
 */
export function NeedsAttention({ base, reads }: { base: string; reads: Loading<Reads> }) {
    const ready = complete(reads);

    if (ready === null) {
        return (
            <Card title="Needs attention">
                <p className={styles.muted}>Checking the cluster…</p>
            </Card>
        );
    }

    const found = attention(base, ready);
    const title =
        found.findings.length === 0
            ? "Needs attention"
            : `Needs attention (${String(found.findings.length)})`;
    return (
        <Card
            title={title}
            description="Topics and ACL records: only those your certificate can see."
        >
            {found.findings.length === 0 ? (
                <p>
                    {found.checked.length === 0
                        ? "Nothing could be checked."
                        : "Nothing needs attention."}
                </p>
            ) : (
                <ul className={styles.stats} aria-label="Needs attention">
                    {found.findings.map((f) => (
                        <li key={f.key}>
                            <FindingRow finding={f} />
                        </li>
                    ))}
                </ul>
            )}
            <div className={styles.stack}>
                {found.checked.length > 0 && (
                    <p className={styles.muted}>Checked {list(found.checked)}.</p>
                )}
                {found.empty.map((e) => (
                    <p key={e} className={styles.muted}>
                        {e}
                    </p>
                ))}
                {found.notChecked.map((n) => (
                    <p key={n} className={styles.muted}>
                        Not checked: {n}
                    </p>
                ))}
            </div>
        </Card>
    );
}

/** The reads once none is loading; null while one is. */
function complete(reads: Loading<Reads>): Reads | null {
    const { nodes, groups, topics, acls, settings } = reads;

    if (
        nodes === undefined ||
        groups === undefined ||
        topics === undefined ||
        acls === undefined ||
        settings === undefined
    ) {
        return null;
    }

    return { nodes, groups, topics, acls, settings };
}

const MARKS = { warning: "▲", info: "●" } as const;

const LEVELS = { warning: "Warning", info: "Note" } as const;

function FindingRow({ finding }: { finding: Finding }) {
    return (
        <div className={styles.finding}>
            <span className={`${styles.findingMark} ${styles[finding.level]}`} aria-hidden="true">
                {MARKS[finding.level]}
            </span>
            <span className={styles.findingText}>
                <span className={styles.visuallyHidden}>{LEVELS[finding.level]}: </span>
                {finding.text}
            </span>
            <Link to={finding.to}>{finding.place} ›</Link>
        </div>
    );
}

/** "5 nodes, 6 groups and 28 topics". */
function list(items: readonly string[]): string {
    if (items.length < 2) {
        return items.join("");
    }

    return `${items.slice(0, -1).join(", ")} and ${items[items.length - 1] ?? ""}`;
}

/** Why there is nothing to show from a read, or null when it has its data or loads. */
function why<T>(read: Read<T> | undefined): string | null {
    return read !== undefined && "missing" in read ? read.missing : null;
}

interface LeadershipProps {
    base: string;
    nodes: Read<readonly NodeInfo[]> | undefined;
    groups: Read<readonly Group[]> | undefined;
}

/**
 * Who leads: the cluster leader on its own line, then the data groups as one whole split by the
 * node that leads them. Only leaders are listed; a node that is not OK is marked, data groups with
 * no leader are a gray part. One node is a sentence instead.
 */
export function Leadership({ base, nodes, groups }: LeadershipProps) {
    return (
        <Card
            title="Leadership"
            description="Each data group has its own leader, which handles its writes."
        >
            <LeadershipBody base={base} nodes={nodes} groups={groups} />
        </Card>
    );
}

/** The most group names a node's line gives; past it, the count. */
const NAMED = 3;

function LeadershipBody({ base, nodes, groups }: LeadershipProps) {
    const missing = why(nodes) ?? why(groups);

    if (missing !== null) {
        return <p className={styles.muted}>{missing}</p>;
    }

    if (nodes === undefined || groups === undefined || !("data" in nodes) || !("data" in groups)) {
        return <p className={styles.muted}>Loading leaders…</p>;
    }

    const data = groups.data.filter((g) => !g.cluster && hosted(g));
    const lacking = left(groups.data);
    const only = nodes.data.length === 1 ? nodes.data[0] : undefined;

    if (only !== undefined && groups.data.every((g) => g.leader === only.id)) {
        return (
            <p>
                With one node, <span className={styles.mono}>{only.address}</span> leads the cluster
                {data.length === 0 ? "" : ` and ${dataGroups(data.length)}`}.
            </p>
        );
    }

    const parts: Part[] = nodes.data
        .filter((n) => data.some((g) => g.leader === n.id))
        .map((n) => nodePart(base, n, data));
    const leaderless = data.filter((g) => g.leader === null || g.leader === undefined).length;

    if (leaderless > 0) {
        parts.push({
            key: "none",
            name: "No leader",
            amount: leaderless,
            figures: plural(leaderless, "group", "groups"),
            to: `${base}/groups`,
            plain: true,
        });
    }

    const cluster = groups.data.find((g) => g.cluster);
    return (
        <div className={styles.stack}>
            {cluster !== undefined && (
                <ClusterLeader base={base} nodes={nodes.data} cluster={cluster} />
            )}
            {data.length === 0 && lacking === null && (
                <p className={styles.muted}>The cluster has no data groups.</p>
            )}
            {data.length > 0 && (
                <Shares
                    label="Data groups led by node"
                    parts={parts}
                    figures={(n) => plural(n, "group", "groups")}
                    percents={false}
                />
            )}
            {lacking !== null && <p className={styles.muted}>{lacking}</p>}
        </div>
    );
}

/** "the one data group", "both data groups", "all 5 data groups". */
function dataGroups(n: number): string {
    if (n === 1) {
        return "the one data group";
    }

    return n === 2 ? "both data groups" : `all ${count(n)} data groups`;
}

interface ClusterLeaderProps {
    base: string;
    nodes: readonly NodeInfo[];
    cluster: Group;
}

/** "Cluster leader: localhost:7444", the node a link, marked when not OK; "none" without one. */
function ClusterLeader({ base, nodes, cluster }: ClusterLeaderProps) {
    const leader = nodes.find((n) => n.id === cluster.leader);

    if (!hosted(cluster)) {
        return (
            <p>
                Cluster leader: <span className={styles.muted}>not known</span>
            </p>
        );
    }

    if (leader === undefined) {
        return (
            <p>
                Cluster leader: <span className={styles.muted}>none</span>
            </p>
        );
    }

    const off = notOk(leader);
    return (
        <p>
            Cluster leader:{" "}
            <Link className={styles.mono} to={nodePath(base, leader.id)}>
                {leader.address}
            </Link>
            {off !== undefined && <> {off}</>}
        </p>
    );
}

/** A badge naming the node's health when it is not OK. */
function notOk(n: NodeInfo): ReactNode {
    const state = n.health as HealthState;
    const health = healthOf(state);
    return state === "ok" ? undefined : <Badge tone={health.tone}>{health.name}</Badge>;
}

/** A leader's part: "Leads default and audit", or the count past three groups. */
function nodePart(base: string, n: NodeInfo, groups: readonly Group[]): Part {
    const led = groups.filter((g) => g.leader === n.id).map((g) => g.name);
    return {
        key: String(n.id),
        name: n.address,
        label: <span className={styles.mono}>{n.address}</span>,
        amount: led.length,
        figures: `Leads ${led.length > NAMED ? count(led.length) : list(led)}`,
        extra: notOk(n),
        to: nodePath(base, n.id),
    };
}

interface DataByGroupProps {
    base: string;
    /** To tell whether a topic's 0 stands. */
    nodes: Read<readonly NodeInfo[]> | undefined;
    groups: Read<readonly Group[]> | undefined;
    topics: Read<readonly Topic[]> | undefined;
}

/**
 * Where the data is: one whole split by data group's log size (the cluster group left out), with each group's size and the messages
 * in its topics the user can see. An empty cluster, or one group holding it all, is a sentence.
 */
export function DataByGroup(props: DataByGroupProps) {
    return (
        <Card title="Data by group">
            <DataBody {...props} />
        </Card>
    );
}

function DataBody({ base, nodes, groups, topics }: DataByGroupProps) {
    const missing = why(groups);

    if (missing !== null) {
        return <p className={styles.muted}>{missing}</p>;
    }

    if (groups === undefined || !("data" in groups) || topics === undefined) {
        return <p className={styles.muted}>Loading data groups…</p>;
    }

    const all = groups.data.filter((g) => !g.cluster && hosted(g));
    const lacking = left(groups.data);
    const lackingLine = lacking === null ? null : <p className={styles.muted}>{lacking}</p>;

    if (all.length === 0) {
        return lackingLine ?? <p className={styles.muted}>The cluster has no data groups.</p>;
    }

    const visible = "data" in topics ? topics.data : undefined;
    const counts = visible === undefined ? null : `Message counts need topic rights.`;
    const total = all.reduce((sum, g) => sum + g.txlogBytes, 0);

    if (total === 0) {
        return (
            <>
                <p className={styles.muted}>No data yet: every data group's log is empty.</p>
                {lackingLine}
            </>
        );
    }

    const holders = all.filter((g) => g.txlogBytes > 0);
    const only = holders.length === 1 ? holders[0] : undefined;
    const where = {
        groups: groups.data,
        nodes: nodes !== undefined && "data" in nodes ? nodes.data : undefined,
    };
    const figures = (g: Group) => groupFigures(g, visible, where);

    if (only !== undefined) {
        return (
            <>
                <p>
                    All data is in <Link to={groupPath(base, only.name)}>{only.name}</Link>:{" "}
                    {figures(only)}.
                </p>
                {visible === undefined && <p className={styles.muted}>{counts}</p>}
                {lackingLine}
            </>
        );
    }

    const parts: Part[] = all.map((g) => ({
        key: g.name,
        name: g.name,
        amount: g.txlogBytes,
        figures: figures(g),
        to: groupPath(base, g.name),
    }));
    return (
        <>
            <Shares label="Log size by group" parts={parts} figures={size} />
            {visible === undefined && <p className={styles.muted}>{counts}</p>}
            {lackingLine}
        </>
    );
}

/** "1.8 GB · 18,402 messages", "at least" where a topic's 0 may not stand, or the size alone. */
function groupFigures(g: Group, topics: readonly Topic[] | undefined, reads: TopicReads): string {
    if (topics === undefined) {
        return size(g.txlogBytes);
    }

    const own = topics.filter((t) => t.group === g.name);
    const messages = own.reduce((sum, t) => sum + t.messageCount, 0);
    const sure = own.every((t) => countKnown(t, reads));
    return `${size(g.txlogBytes)} · ${sure ? "" : "at least "}${plural(messages, "message", "messages")}`;
}

/** The line saying which data groups a card left out, or null when none: their figures are not known. */
function left(groups: readonly Group[]): string | null {
    const n = groups.filter((g) => !g.cluster && !hosted(g)).length;

    if (n === 0) {
        return null;
    }

    const which = n === 1 ? "1 data group is" : `${count(n)} data groups are`;
    return `${which} left out: the node that answered does not run ${n === 1 ? "it" : "them"}.`;
}
