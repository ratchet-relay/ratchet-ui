import { useState } from "react";
import { Link, useSearchParams } from "react-router";
import { SelectField } from "../components/SelectField/SelectField";
import { Table, type Column } from "../components/Table/Table";
import { TextField } from "../components/TextField/TextField";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { count, retention, size } from "./format";
import { PageHead } from "./PageHead";
import { useTopics, type Topic } from "./queries";
import { Reading } from "./Reading";
import { Refresh } from "./Refresh";
import { mayListTopics, NO_TOPICS } from "./rights";

const TITLE = "Topics you can see";

const ABOUT = "The server lists only topics your certificate may publish, consume or administer.";

/**
 * The topics the certificate may see (the canvas's Topics, create and drop left for F6): one read
 * of the whole list, filtered in the browser by name and by group (`?group=`, which the Groups
 * page links to).
 */
export function Topics() {
    const { cluster, me } = useClusterView();
    const allowed = mayListTopics(me);
    const topics = useTopics(cluster.id, allowed);
    return (
        <div className={styles.page}>
            <PageHead title="Topics" actions={<Refresh queries={allowed ? [topics] : []} />} />
            <Reading
                query={topics}
                allowed={allowed}
                loading="Loading topics"
                withheld={<TopicsTable topics={[]} description={ABOUT} empty={NO_TOPICS} />}
            >
                {(t) => <Filtered topics={t.topics} />}
            </Reading>
        </div>
    );
}

/** The list under its two filters. */
function Filtered({ topics }: { topics: readonly Topic[] }) {
    const [params, setParams] = useSearchParams();
    const [name, setName] = useState("");
    const group = params.get("group") ?? "";
    // A group in the address that no topic is in still shows as chosen.
    const groups = [...new Set([...topics.map((t) => t.group), ...(group === "" ? [] : [group])])];
    const needle = name.trim().toLowerCase();
    const shown = topics.filter(
        (t) => t.name.toLowerCase().includes(needle) && (group === "" || t.group === group),
    );
    const filtered = shown.length !== topics.length;
    const counted = filtered
        ? `${count(shown.length)} of ${count(topics.length)} topics.`
        : `${count(topics.length)} ${topics.length === 1 ? "topic" : "topics"}.`;
    const chooseGroup = (value: string) => {
        setParams(value === "" ? {} : { group: value }, { replace: true });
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
                        chooseGroup(e.target.value);
                    }}
                />
            </div>
            <TopicsTable
                topics={shown}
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

interface TopicsTableProps {
    topics: readonly Topic[];
    description: string;
    empty: string;
}

function TopicsTable({ topics, description, empty }: TopicsTableProps) {
    const { cluster } = useClusterView();
    return (
        <Table
            title={TITLE}
            description={description}
            columns={columns(`/c/${String(cluster.id)}/topics/`)}
            rows={topics}
            rowKey={(t) => t.name}
            sort={{ column: "name", direction: "ascending" }}
            empty={empty}
        />
    );
}

function columns(base: string): Column<Topic>[] {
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
            cell: (t) => count(t.messageCount),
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
