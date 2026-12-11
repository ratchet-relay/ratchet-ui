import { useState } from "react";
import { Link, useSearchParams } from "react-router";
import { Button } from "../components/Button/Button";
import { MenuItem, MenuLink, MenuSeparator, RowMenu } from "../components/Menu/Menu";
import { SelectField } from "../components/SelectField/SelectField";
import { Table, type Column } from "../components/Table/Table";
import { TextField } from "../components/TextField/TextField";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { CreateTopic } from "./CreateTopic";
import { DropTopic } from "./DropTopic";
import { count, retention, size } from "./format";
import { PageHead } from "./PageHead";
import { countKnown, topicPasses, type TopicCheck, type TopicReads } from "./attention";
import { MessageCount, useGroupReads } from "./Unsure";
import { useAcls, useTopics, type Topic } from "./queries";
import { Reading } from "./Reading";
import { Refresh } from "./Refresh";
import { mayAdminister, mayCreateTopics, mayListTopics, NO_TOPICS } from "./rights";

const TITLE = "Topics you can see";

const ABOUT = "The server lists only topics your certificate may publish, consume or administer.";

/**
 * The topics the certificate may see (the canvas's Topics): one read of the whole list, filtered in
 * the browser by name, by group (`?group=`, which the Groups page links to) and by what the
 * Overview's Needs attention card found (`?check=`). Create topic for an admin on `*` or of any
 * topic pattern; a row's menu drops a topic its admin may drop.
 */
export function Topics() {
    const { cluster, me } = useClusterView();
    const allowed = mayListTopics(me);
    const topics = useTopics(cluster.id, allowed);
    const [creating, setCreating] = useState(false);
    const [dropping, setDropping] = useState<string | null>(null);
    const actions = (
        <>
            <Refresh queries={allowed ? [topics] : []} />
            {mayCreateTopics(me) && (
                <Button
                    variant="primary"
                    small
                    onClick={() => {
                        setCreating(true);
                    }}
                >
                    Create topic
                </Button>
            )}
        </>
    );
    return (
        <div className={styles.page}>
            <PageHead title="Topics" actions={actions} />
            <Reading
                query={topics}
                allowed={allowed}
                loading="Loading topics"
                withheld={
                    <TopicsTable topics={[]} reads={{}} description={ABOUT} empty={NO_TOPICS} />
                }
            >
                {(t) => <Filtered topics={t.topics} onDrop={setDropping} />}
            </Reading>
            <CreateTopic open={creating} onOpenChange={setCreating} />
            <DropTopic
                name={dropping}
                onClose={() => {
                    setDropping(null);
                }}
            />
        </div>
    );
}

interface FilteredProps {
    topics: readonly Topic[];
    /** Opens the drop dialog for a topic. */
    onDrop: (name: string) => void;
}

/** The Show filter's choices: what the Overview's Needs attention card links to. */
const CHECKS: readonly (readonly [TopicCheck, string])[] = [
    ["empty", "Holding no messages"],
    ["forever", "Kept forever"],
    ["noRecords", "Without ACL records of their own"],
];

/** The list under its three filters. */
function Filtered({ topics, onDrop }: FilteredProps) {
    const reads = useTopicReads();
    const [params, setParams] = useSearchParams();
    const [name, setName] = useState("");
    const group = params.get("group") ?? "";
    const asked = params.get("check");
    // A check the user's reads cannot answer is not offered.
    const checks = CHECKS.filter(([c]) => offered(c, reads));
    const check = checks.find(([c]) => c === asked)?.[0];
    // A group in the address that no topic is in still shows as chosen.
    const groups = [...new Set([...topics.map((t) => t.group), ...(group === "" ? [] : [group])])];
    const needle = name.trim().toLowerCase();
    const shown = topics.filter(
        (t) =>
            t.name.toLowerCase().includes(needle) &&
            (group === "" || t.group === group) &&
            (check === undefined || topicPasses(check, t, reads)),
    );
    const filtered = shown.length !== topics.length;
    const counted = filtered
        ? `${count(shown.length)} of ${count(topics.length)} topics.`
        : `${count(topics.length)} ${topics.length === 1 ? "topic" : "topics"}.`;
    const change = (key: string, value: string) => {
        const next = new URLSearchParams(params);

        if (value === "") {
            next.delete(key);
        } else {
            next.set(key, value);
        }

        setParams(next, { replace: true });
    };
    return (
        <>
            <div className={styles.filters}>
                <TextField
                    label="Filter"
                    type="search"
                    placeholder="Topic name"
                    value={name}
                    onChange={(e) => {
                        setName(e.target.value);
                    }}
                />
                <SelectField
                    label="Group"
                    value={group}
                    options={[["", "All groups"], ...groups.sort().map((g) => [g, g] as const)]}
                    onChange={(e) => {
                        change("group", e.target.value);
                    }}
                />
                <SelectField
                    label="Show"
                    value={check ?? ""}
                    options={[["", "All topics"], ...checks]}
                    onChange={(e) => {
                        change("check", e.target.value);
                    }}
                />
            </div>
            <TopicsTable
                topics={shown}
                reads={reads}
                onDrop={onDrop}
                description={`${counted} ${ABOUT}`}
                empty={
                    filtered
                        ? "No topic matches the filter."
                        : "The cluster lists no topic for your certificate."
                }
            />
        </>
    );
}

/**
 * What the Show filter and the message counts read besides the topics: the whole ACL table, and
 * the groups and nodes (monitor or admin on `*`), each undefined where it is not read.
 */
function useTopicReads(): TopicReads {
    const { cluster } = useClusterView();
    const acls = useAcls(cluster.id).data;
    return { rules: acls?.view === "all" ? acls.rules : undefined, ...useGroupReads() };
}

/** Whether the reads can answer a check: records need the whole table, empty the groups. */
function offered(check: TopicCheck, reads: TopicReads): boolean {
    switch (check) {
        case "noRecords":
            return reads.rules !== undefined;
        case "empty":
            return reads.groups !== undefined && reads.nodes !== undefined;
        case "forever":
            return true;
    }
}

interface TopicsTableProps {
    topics: readonly Topic[];
    /** For the message counts: whether a 0 stands. */
    reads: TopicReads;
    description: string;
    empty: string;
    /** Opens the drop dialog; without it the rows have no menu. */
    onDrop?: (name: string) => void;
}

function TopicsTable({ topics, reads, description, empty, onDrop }: TopicsTableProps) {
    const { cluster, me } = useClusterView();
    const base = `/c/${String(cluster.id)}/topics/`;
    const menu = (t: Topic) => (
        <RowMenu name={t.name}>
            <MenuLink to={base + encodeURIComponent(t.name)}>Open</MenuLink>
            {onDrop !== undefined && mayAdminister(me, t) && (
                <>
                    <MenuSeparator />
                    <MenuItem
                        danger
                        onSelect={() => {
                            onDrop(t.name);
                        }}
                    >
                        Drop topic
                    </MenuItem>
                </>
            )}
        </RowMenu>
    );
    return (
        <Table
            title={TITLE}
            description={description}
            columns={columns(base, reads)}
            rows={topics}
            rowMenu={menu}
            rowKey={(t) => t.name}
            sort={{ column: "name", direction: "ascending" }}
            empty={empty}
        />
    );
}

function columns(base: string, reads: TopicReads): Column<Topic>[] {
    return [
        {
            key: "name",
            header: "Name",
            sortValue: (t) => t.name,
            cell: (t) => (
                <Link className={styles.mono} to={base + encodeURIComponent(t.name)}>
                    {t.name}
                </Link>
            ),
        },
        { key: "group", header: "Group", sortValue: (t) => t.group, cell: (t) => t.group },
        {
            key: "partitions",
            header: "Partitions",
            numeric: true,
            sortValue: (t) => t.partitions,
            cell: (t) => count(t.partitions),
        },
        {
            key: "messages",
            header: "Messages",
            numeric: true,
            sortValue: (t) => t.messageCount,
            cell: (t) => <MessageCount topic={t} known={countKnown(t, reads)} />,
        },
        { key: "retention", header: "Retention", cell: (t) => retention(t.retentionMs) },
        {
            key: "max",
            header: "Max message",
            numeric: true,
            sortValue: (t) => t.maxMessageBytes,
            cell: (t) => size(t.maxMessageBytes),
        },
    ];
}
