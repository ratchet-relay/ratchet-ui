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
import { count, healthOf } from "./format";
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

/** A finding, the whole row opening the list to act on it in, named at the right. */
function FindingRow({ finding }: { finding: Finding }) {
    return (
        <Link to={finding.to} className={styles.finding}>
            <span className={`${styles.findingMark} ${styles[finding.level]}`} aria-hidden="true">
                {MARKS[finding.level]}
            </span>
            <span className={styles.findingText}>
                <span className={styles.visuallyHidden}>{LEVELS[finding.level]}:</span>{" "}
                {finding.text}
            </span>{" "}
            <span className={styles.findingPlace}>
                {finding.place}
                <span aria-hidden="true"> ›</span>
            </span>
        </Link>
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
 * Where the messages are: the messages of the topics the user can see, one whole split by data
 * group. Counted from the topic list (a group's log size is the space its log files reserve, not
 * its data); a 0 that may come from a node not running the group makes its group "at least". No
 * topics, no messages, or one group holding them all is a sentence.
 */
export function DataByGroup(props: DataByGroupProps) {
    return (
        <Card title="Data by group" description="Messages in the topics your certificate can see.">
            <DataBody {...props} />
        </Card>
    );
}

/** A group's messages in the visible topics, its topic count, and whether every count stands. */
interface Tally {
    group: string;
    messages: number;
    topics: number;
    sure: boolean;
}

function DataBody({ base, nodes, groups, topics }: DataByGroupProps) {
    const missing = why(topics);

    if (missing !== null) {
        return <p className={styles.muted}>{missing}</p>;
    }

    // The groups and nodes tell whether a 0 stands; wait for them unless they are withheld.
    if (
        topics === undefined ||
        !("data" in topics) ||
        groups === undefined ||
        nodes === undefined
    ) {
        return <p className={styles.muted}>Loading topics…</p>;
    }

    const reads = { groups: data(groups), nodes: data(nodes) };
    const tallies = tally(topics.data, reads);

    if (tallies.length === 0) {
        return <p className={styles.muted}>No topics you can see yet.</p>;
    }

    const total = tallies.reduce((sum, t) => sum + t.messages, 0);

    if (total === 0) {
        return (
            <p className={styles.muted}>
                {tallies.every((t) => t.sure)
                    ? "No messages yet in the topics you can see."
                    : "No messages counted: some topics read as 0 from a node that may not run their group."}
            </p>
        );
    }

    const holders = tallies.filter((t) => t.messages > 0);
    const only = holders.length === 1 && tallies.length === 1 ? holders[0] : undefined;

    if (only !== undefined) {
        return (
            <p>
                All are in <Link to={groupPath(base, only.group)}>{only.group}</Link>:{" "}
                {figures(only)}.
            </p>
        );
    }

    const parts: Part[] = tallies.map((t) => ({
        key: t.group,
        name: t.group,
        amount: t.messages,
        figures: figures(t),
        to: groupPath(base, t.group),
    }));
    return (
        <Shares
            label="Messages by group"
            parts={parts}
            figures={(n) => plural(n, "message", "messages")}
        />
    );
}

/** The visible topics' messages per group, in group name order. */
function tally(topics: readonly Topic[], reads: TopicReads): Tally[] {
    const byGroup = new Map<string, Tally>();

    for (const t of topics) {
        const was = byGroup.get(t.group) ?? { group: t.group, messages: 0, topics: 0, sure: true };
        byGroup.set(t.group, {
            group: t.group,
            messages: was.messages + t.messageCount,
            topics: was.topics + 1,
            sure: was.sure && countKnown(t, reads),
        });
    }

    return [...byGroup.values()].sort((a, b) => a.group.localeCompare(b.group));
}

/**
 * "18,402 messages · 3 topics"; "at least" where a topic's 0 may not stand, "not counted" where no
 * count stands at all.
 */
function figures(t: Tally): string {
    const topics = plural(t.topics, "topic", "topics");

    if (t.sure) {
        return `${plural(t.messages, "message", "messages")} · ${topics}`;
    }

    return t.messages === 0
        ? `not counted · ${topics}`
        : `at least ${plural(t.messages, "message", "messages")} · ${topics}`;
}

/** A read's data, or undefined where it is withheld or failed. */
function data<T>(read: Read<T>): T | undefined {
    return "data" in read ? read.data : undefined;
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
