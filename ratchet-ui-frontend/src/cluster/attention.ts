import type { HealthState } from "../api/values";
import { count, nodeName } from "./format";
import type { AclRule, AclTable, ClusterSettings, Group, NodeInfo, Topic } from "./queries";

/**
 * Whether an ACL pattern matches a topic, as the server decides (`acl_pattern.c`, mirrored by the
 * backend's `AclPatterns`): a pattern that ends in `*` matches every value that starts with what
 * comes before the `*`; any other pattern matches only itself.
 */
export function patternMatches(pattern: string, value: string): boolean {
    if (pattern.endsWith("*")) {
        return value.startsWith(pattern.slice(0, -1));
    }

    return pattern === value;
}

/** The topic pattern of records that cover every topic. */
const ALL = "*";

/** A node's report older than this is stale. */
export const STALE_MS = 60_000;

/** The share of the group limit past which the Overview warns. */
const NEAR_LIMIT = 0.8;

/** The fewest voters a group needs to keep working after losing one. */
const SAFE_VOTERS = 3;

/** What a read gave, or why there is nothing: the user may not read it, or it failed. */
export type Read<T> = { data: T } | { missing: string };

/** The Overview's reads, as the checks take them. */
export interface Reads {
    /** The cluster's nodes, from its health. */
    nodes: Read<readonly NodeInfo[]>;
    groups: Read<readonly Group[]>;
    topics: Read<readonly Topic[]>;
    acls: Read<AclTable>;
    settings: Read<ClusterSettings>;
}

/** Something to fix (warning) or worth knowing (info), and the list to act on it in. */
export interface Finding {
    key: string;
    level: "warning" | "info";
    text: string;
    /** The list, filtered to what the finding is about where the list can. */
    to: string;
    /** The list's name, for the link. */
    place: string;
}

/** The checks' result, with what was checked, what could not be, and what had nothing in it. */
export interface Attention {
    /** Warnings first. */
    findings: Finding[];
    /** "5 nodes", "6 groups", ... */
    checked: string[];
    /** "Topics: your certificate has no rights on any topic here." */
    notChecked: string[];
    /** "No topics yet." */
    empty: string[];
}

/** The topic filters a finding opens (`/topics?check=`). */
export type TopicCheck = "empty" | "forever" | "noRecords";

/** The ACL record filters a finding opens (`/acls?check=`). */
export type AclCheck = "noTopic" | "adminAll";

/** "1 topic", "3 topics". */
export function plural(n: number, one: string, many: string): string {
    return `${count(n)} ${n === 1 ? one : many}`;
}

function data<T>(read: Read<T>): T | undefined {
    return "data" in read ? read.data : undefined;
}

/**
 * Whether the node that answered runs the group. Only then are its leader, members, log files and
 * state known: from any other node they come empty, 0 and not degraded (SDK `DataGroupInfo`).
 */
export function hosted(g: Group): boolean {
    return g.hostedByAnsweringNode;
}

/** The quiet word for a group value the answering node does not know. */
export const NOT_KNOWN = "Not known";

/** Why a group value is not known, for a hover or a line under a card. */
export const NOT_HOSTED =
    "The node that answered does not run this group: its leader, members, log files and state are known only from a node that does.";

/** What the topic checks and filters read besides the topics; a missing read is undefined. */
export interface TopicReads {
    /** The rules of the whole ACL table (view `all`), for the records check. */
    rules?: readonly AclRule[] | undefined;
    groups?: readonly Group[] | undefined;
    nodes?: readonly NodeInfo[] | undefined;
}

/**
 * Whether a topic's message count stands. A node that does not run the topic's group lists it
 * with 0 (SDK `TopicInfo.messageCount`), and the list does not say which node answered. So a count
 * above 0 stands; a 0 only when the group runs on every node, as a node running it lists it.
 */
export function countKnown(t: Topic, reads: TopicReads): boolean {
    if (t.messageCount > 0) {
        return true;
    }

    const group = reads.groups?.find((g) => g.name === t.group);
    const nodes = reads.nodes;

    if (group === undefined || nodes === undefined || nodes.length === 0 || !hosted(group)) {
        return false;
    }

    return nodes.every((n) => group.members.includes(n.id));
}

/** Why a 0 may not be the topic's count, for a hover. */
export function zeroWhy(t: Topic): string {
    return `Read from one node: 0, or the node that answered does not run ${t.group}.`;
}

/** Whether a topic passes a topic filter; one whose read is missing passes none. */
export function topicPasses(check: TopicCheck, t: Topic, reads: TopicReads): boolean {
    const rules = reads.rules;

    switch (check) {
        case "empty":
            return t.messageCount === 0 && countKnown(t, reads);
        case "forever":
            return t.retentionMs !== null && t.retentionMs !== undefined && t.retentionMs < 0;
        case "noRecords":
            return rules !== undefined && !ownRecord(t, rules);
    }
}

/** Whether a record other than one on every topic names the topic. */
function ownRecord(t: Topic, rules: readonly AclRule[]): boolean {
    return rules.some((r) => r.topic !== ALL && patternMatches(r.topic, t.name));
}

/** Whether an ACL record passes an ACL filter; without the topics, none matches no topic. */
export function recordPasses(
    check: AclCheck,
    r: AclRule,
    topics: readonly Topic[] | undefined,
): boolean {
    if (check === "adminAll") {
        return r.topic === ALL && r.actions.includes("admin");
    }

    return (
        topics !== undefined &&
        r.topic !== ALL &&
        !topics.some((t) => patternMatches(r.topic, t.name))
    );
}

/**
 * What needs attention on a cluster, worked out in the browser from the Overview's reads: leaders,
 * voters, stale reports and the group limit; topics empty, kept forever or without records;
 * ACL records. A check whose read is missing is listed as not checked, with why.
 */
export function attention(base: string, reads: Reads): Attention {
    const nodes = data(reads.nodes);
    const groups = data(reads.groups);
    const topics = data(reads.topics);
    const acls = data(reads.acls);
    const settings = data(reads.settings);
    const found: Finding[] = [];
    const result: Attention = { findings: found, checked: [], notChecked: [], empty: [] };
    note(result, reads);

    if (nodes !== undefined) {
        found.push(...nodeFindings(base, nodes));
    }

    if (nodes !== undefined && groups !== undefined) {
        const known = groups.filter(hosted);
        found.push(...leaderFindings(base, nodes, known), ...voterFindings(base, nodes, known));
        unhosted(result, groups);
    }

    if (groups !== undefined && settings !== undefined) {
        found.push(...limitFindings(base, groups, settings));
    }

    if (topics !== undefined) {
        const rules = acls?.view === "all" ? acls.rules : undefined;
        found.push(...topicFindings(base, topics, { rules, groups, nodes }));
        unsureZeros(result, topics, { groups, nodes });
    }

    if (acls !== undefined) {
        found.push(...aclFindings(base, acls, topics));
    }

    found.sort((a, b) => (a.level === b.level ? 0 : a.level === "warning" ? -1 : 1));
    return result;
}

/** What was checked, what could not be and why, and what had nothing to check. */
function note(result: Attention, reads: Reads) {
    const sources: [Read<{ length: number } | AclTable>, string, string, string][] = [
        [reads.nodes, "node", "nodes", "The cluster lists no nodes."],
        [reads.groups, "group", "groups", "The cluster lists no data groups."],
        [reads.topics, "topic", "topics", "No topics yet."],
        [reads.acls, "ACL record", "ACL records", "No ACL records."],
    ];

    for (const [read, one, many, none] of sources) {
        if ("missing" in read) {
            result.notChecked.push(`${capital(many)}: ${read.missing}`);
            continue;
        }

        const n = "rules" in read.data ? read.data.rules.length : read.data.length;

        if (n === 0) {
            result.empty.push(none);
        } else {
            result.checked.push(plural(n, one, many));
        }
    }

    if ("missing" in reads.settings) {
        result.notChecked.push(`The group limit: ${reads.settings.missing}`);
    }

    const acls = data(reads.acls);

    if (acls !== undefined && acls.view !== "all" && "data" in reads.topics) {
        result.notChecked.push(
            "Topics without records, and records that match no topic: they need the whole ACL table (admin on *).",
        );
    }
}

/** The groups whose leaders and voters could not be checked, because the answering node lacks them. */
function unhosted(result: Attention, groups: readonly Group[]) {
    const n = groups.filter((g) => !hosted(g)).length;

    if (n > 0) {
        result.notChecked.push(
            `Leaders and voters of ${plural(n, "group", "groups")}: the node that answered does not run ${n === 1 ? "it" : "them"}.`,
        );
    }
}

/** The topics left out of the empty check: a 0 that may come from a node not running the group. */
function unsureZeros(result: Attention, topics: readonly Topic[], reads: TopicReads) {
    const n = topics.filter((t) => !countKnown(t, reads)).length;

    if (n > 0) {
        result.notChecked.push(
            `Empty topics: ${plural(n, "topic reads", "topics read")} as 0 from a node that may not run ${n === 1 ? "its group" : "their groups"}.`,
        );
    }
}

function capital(text: string): string {
    return text.charAt(0).toUpperCase() + text.slice(1);
}

function troubled(n: NodeInfo): boolean {
    return (n.health as HealthState) !== "ok";
}

function nodeFindings(base: string, nodes: readonly NodeInfo[]): Finding[] {
    const stale = nodes.filter((n) => (n.healthReportAgeMs ?? 0) > STALE_MS).length;

    if (stale === 0) {
        return [];
    }

    return [
        {
            key: "stale",
            level: "warning",
            text: `${plural(stale, "node", "nodes")} last reported over a minute ago`,
            to: `${base}/nodes`,
            place: "Nodes",
        },
    ];
}

function leaderFindings(
    base: string,
    nodes: readonly NodeInfo[],
    groups: readonly Group[],
): Finding[] {
    const found: Finding[] = [];
    const to = `${base}/groups`;
    const leaderless = groups.filter((g) => g.leader === null || g.leader === undefined).length;

    if (leaderless > 0) {
        const text = `${plural(leaderless, "group has", "groups have")} no leader`;
        found.push({ key: "leaderless", level: "warning", text, to, place: "Groups" });
    }

    const weak = groups.filter((g) => nodes.some((n) => n.id === g.leader && troubled(n))).length;

    if (weak > 0) {
        const text = `${plural(weak, "group is", "groups are")} led by a node that is not OK`;
        found.push({ key: "weakLeader", level: "warning", text, to, place: "Groups" });
    }

    const notOpen = notOpenFinding(nodes, groups);

    if (notOpen !== null) {
        found.push({ key: "notOpen", level: "warning", text: notOpen, to, place: "Groups" });
    }

    const heavy = imbalance(nodes, groups);

    if (heavy !== null) {
        found.push({ key: "imbalance", level: "warning", text: heavy, to, place: "Groups" });
    }

    return found;
}

/**
 * The node leading clearly more than an even share of the led data groups (more than one over it),
 * as a sentence; null when the leaders are spread well enough, or there is one voting node. The
 * cluster group is left out: its leader handles members and settings, not data writes.
 */
function imbalance(nodes: readonly NodeInfo[], groups: readonly Group[]): string | null {
    const voting = nodes.filter((n) => n.voting);
    const led = groups.filter((g) => !g.cluster && g.leader !== null && g.leader !== undefined);

    if (voting.length < 2 || led.length < 2) {
        return null;
    }

    const even = Math.ceil(led.length / voting.length);
    const counts = voting.map((n) => ({ n, led: led.filter((g) => g.leader === n.id).length }));
    const top = counts.reduce((a, b) => (b.led > a.led ? b : a));

    if (top.led <= even + 1) {
        return null;
    }

    return `${top.n.address} leads ${count(top.led)} of ${count(led.length)} data groups; an even share is ${count(even)}`;
}

/**
 * The groups some members reported as not open on them (closed, lost or held out): one group by
 * name and nodes, more by number; null when none.
 */
function notOpenFinding(nodes: readonly NodeInfo[], groups: readonly Group[]): string | null {
    const closed = groups.filter((g) => g.membersNotOpen.length > 0);
    const first = closed[0];

    if (first === undefined) {
        return null;
    }

    if (closed.length > 1) {
        return `${count(closed.length)} groups are not open on some of their members`;
    }

    const names = first.membersNotOpen.map((id) => nodeName(id, nodes)).join(", ");
    return `${first.name} is not open on ${names}`;
}

function voterFindings(
    base: string,
    nodes: readonly NodeInfo[],
    groups: readonly Group[],
): Finding[] {
    const found: Finding[] = [];
    const voting = nodes.filter((n) => n.voting).length;

    if (groups.length > 0 && voting < SAFE_VOTERS) {
        found.push({
            key: "fewVoting",
            level: "info",
            text: `With ${plural(voting, "voting node", "voting nodes")}, no group keeps working if one fails`,
            to: `${base}/nodes`,
            place: "Nodes",
        });
    } else {
        const thin = groups.filter((g) => g.voters.length < SAFE_VOTERS);

        if (thin.length > 0) {
            const first = thin[0];
            const text =
                thin.length === 1 && first !== undefined
                    ? `${first.name} has ${plural(first.voters.length, "voter", "voters")}; a group needs ${String(SAFE_VOTERS)} to keep working if one fails`
                    : `${count(thin.length)} groups have fewer than ${String(SAFE_VOTERS)} voters`;
            found.push({
                key: "thin",
                level: "warning",
                text,
                to: `${base}/groups`,
                place: "Groups",
            });
        }
    }

    const down = new Set(nodes.filter(troubled).map((n) => n.id));
    const exposed = groups.filter((g) => g.voters.some((v) => down.has(v))).length;

    if (exposed > 0) {
        found.push({
            key: "votersDown",
            level: "warning",
            text: `${plural(exposed, "group has", "groups have")} voters on nodes that are not OK`,
            to: `${base}/nodes?health=notOk`,
            place: "Nodes",
        });
    }

    return found;
}

function limitFindings(
    base: string,
    groups: readonly Group[],
    settings: ClusterSettings,
): Finding[] {
    if (settings.maxGroups <= 0 || groups.length < settings.maxGroups * NEAR_LIMIT) {
        return [];
    }

    return [
        {
            key: "groupLimit",
            level: "warning",
            text: `${count(groups.length)} of ${count(settings.maxGroups)} groups: close to the cluster's limit`,
            to: `${base}/settings`,
            place: "Cluster settings",
        },
    ];
}

function topicFindings(base: string, topics: readonly Topic[], reads: TopicReads): Finding[] {
    const found: Finding[] = [];
    const rules = reads.rules;
    const pick = (check: TopicCheck) => topics.filter((t) => topicPasses(check, t, reads));
    const to = (check: TopicCheck) => `${base}/topics?check=${check}`;
    const forever = pick("forever");

    if (forever.length > 0) {
        found.push({
            key: "forever",
            level: "info",
            text: `${plural(forever.length, "topic keeps", "topics keep")} messages forever${held(forever, reads)}`,
            to: to("forever"),
            place: "Topics",
        });
    }

    const empty = pick("empty");

    if (empty.length > 0) {
        found.push({
            key: "empty",
            level: "info",
            text: `${plural(empty.length, "topic holds", "topics hold")} no messages`,
            to: to("empty"),
            place: "Topics",
        });
    }

    const bare = pick("noRecords");

    if (rules !== undefined && bare.length > 0) {
        found.push({
            key: "noRecords",
            level: "info",
            text:
                bare.length === 1
                    ? "1 topic has no ACL records of its own: only principals with rights on * can use it"
                    : `${count(bare.length)} topics have no ACL records of their own: only principals with rights on * can use them`,
            to: to("noRecords"),
            place: "Topics",
        });
    }

    return found;
}

/**
 * " (7 messages so far)", " (at least 7 messages so far)" where a topic's 0 may not stand, or
 * nothing when no count stands at all.
 */
function held(topics: readonly Topic[], reads: TopicReads): string {
    const sum = topics.reduce((total, t) => total + t.messageCount, 0);
    const sure = topics.every((t) => countKnown(t, reads));

    if (sure) {
        return ` (${plural(sum, "message", "messages")} so far)`;
    }

    return sum === 0 ? "" : ` (at least ${plural(sum, "message", "messages")} so far)`;
}

function aclFindings(
    base: string,
    acls: AclTable,
    topics: readonly Topic[] | undefined,
): Finding[] {
    const found: Finding[] = [];
    const to = (check: AclCheck) => `${base}/acls?check=${check}`;

    if (acls.view === "all" && topics !== undefined) {
        const dangling = acls.rules.filter((r) => recordPasses("noTopic", r, topics)).length;

        if (dangling > 0) {
            found.push({
                key: "noTopic",
                level: "info",
                text: `${plural(dangling, "ACL record matches", "ACL records match")} no topic`,
                to: to("noTopic"),
                place: "ACLs",
            });
        }
    }

    const admins = new Set(
        acls.rules.filter((r) => recordPasses("adminAll", r, topics)).map((r) => r.principal),
    );

    if (admins.size > 1) {
        found.push({
            key: "adminAll",
            level: "info",
            text: `${plural(admins.size, "principal is", "principals are")} admin on *`,
            to: to("adminAll"),
            place: "ACLs",
        });
    }

    return found;
}
