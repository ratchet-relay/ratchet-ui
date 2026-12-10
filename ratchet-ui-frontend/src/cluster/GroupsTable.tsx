import type { ReactNode } from "react";
import { Link } from "react-router";
import { Badge } from "../components/Badge/Badge";
import { Table, type Column } from "../components/Table/Table";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { count, nodeName, size } from "./format";
import type { Group, NodeInfo } from "./queries";

interface GroupsTableProps {
    title: string;
    description?: ReactNode;
    actions?: ReactNode;
    groups: readonly Group[];
    /** The cluster's nodes, to name leaders, voters and learners by address; empty: by id. */
    nodes: readonly NodeInfo[];
    /** The quiet line when there are no rows. */
    empty?: ReactNode;
}

/** The data groups, in the cluster's order: the cluster group, the default, then the rest. */
export function GroupsTable({
    title,
    description,
    actions,
    groups,
    nodes,
    empty,
}: GroupsTableProps) {
    const { cluster } = useClusterView();
    return (
        <Table
            title={title}
            description={description}
            actions={actions}
            columns={columns(nodes, `/c/${String(cluster.id)}/topics`)}
            rows={groups}
            rowKey={(g) => g.name}
            empty={empty}
        />
    );
}

/** The columns; a group's topic count opens Topics filtered to the group (under `topics`). */
function columns(nodes: readonly NodeInfo[], topics: string): Column<Group>[] {
    const names = (ids: readonly number[]) => <NodeNames ids={ids} nodes={nodes} />;
    return [
        {
            key: "group",
            header: "Group",
            sortValue: (g) => g.name,
            cell: (g) => (
                <span className={styles.inline}>
                    {g.name}
                    {g.cluster && <Badge>Cluster</Badge>}
                    {g.default && <Badge>Default</Badge>}
                </span>
            ),
        },
        {
            key: "leader",
            header: "Leader",
            cell: (g) => (g.leader === null || g.leader === undefined ? "None" : names([g.leader])),
        },
        { key: "voters", header: "Voters", cell: (g) => names(g.voters) },
        { key: "learners", header: "Learners", cell: (g) => names(g.learners) },
        {
            key: "topics",
            header: "Topics",
            numeric: true,
            sortValue: (g) => g.topicCount,
            cell: (g) =>
                g.topicCount === 0 ? (
                    "0"
                ) : (
                    <Link
                        to={`${topics}?${new URLSearchParams({ group: g.name }).toString()}`}
                        aria-label={`Topics in ${g.name}`}
                    >
                        {count(g.topicCount)}
                    </Link>
                ),
        },
        {
            key: "log",
            header: "Log size",
            numeric: true,
            sortValue: (g) => g.txlogBytes,
            cell: (g) => size(g.txlogBytes),
        },
        { key: "placement", header: "Placement", cell: placement },
        { key: "state", header: "State", cell: state },
    ];
}

/** Nodes by address, one per line; "None" when there are none. */
function NodeNames({ ids, nodes }: { ids: readonly number[]; nodes: readonly NodeInfo[] }) {
    if (ids.length === 0) {
        return "None";
    }

    return (
        <span className={styles.names}>
            {ids.map((id) => (
                <span key={id} className={styles.mono}>
                    {nodeName(id, nodes)}
                </span>
            ))}
        </span>
    );
}

/** Where the group's nodes may be: its zone and tags, or None. */
function placement(g: Group): string {
    const parts: string[] = [];

    if (g.zoneFilter !== null && g.zoneFilter !== undefined) {
        parts.push(`zone ${g.zoneFilter}`);
    }

    for (const tag of g.tagFilters) {
        parts.push(`tag ${tag}`);
    }

    return parts.length === 0 ? "None" : parts.join(", ");
}

function state(g: Group): ReactNode {
    return (
        <span className={styles.inline}>
            {g.degraded ? <Badge tone="warning">Degraded</Badge> : <Badge tone="success">OK</Badge>}
            {g.transferRunning && <Badge tone="info">Leader moving</Badge>}
        </span>
    );
}
