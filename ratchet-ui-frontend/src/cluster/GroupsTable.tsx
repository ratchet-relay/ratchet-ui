import type { ReactNode } from "react";
import { Badge } from "../components/Badge/Badge";
import { Table, type Column, type Selection } from "../components/Table/Table";
import styles from "./cluster.module.css";
import { count, nodeName, size } from "./format";
import { PAGE_SIZE } from "./NodesTable";
import type { Group, NodeInfo } from "./queries";

interface GroupsTableProps {
    description?: ReactNode;
    /** Filters over the rows. */
    toolbar?: ReactNode;
    groups: readonly Group[];
    /** The cluster's nodes, to name leaders, voters and learners by address; empty: by id. */
    nodes: readonly NodeInfo[];
    /** The chosen group, shown under the list. */
    select?: Selection<Group>;
    /** The quiet line when there are no rows. */
    empty?: ReactNode;
}

/**
 * The data groups, in the cluster's order (the cluster group, the default, then the rest) until a
 * heading sorts them.
 */
export function GroupsTable(props: GroupsTableProps) {
    const { description, toolbar, groups, nodes, select, empty } = props;
    return (
        <Table
            title="Groups"
            description={description}
            toolbar={toolbar}
            columns={groupColumns(nodes)}
            rows={groups}
            rowKey={(g) => g.name}
            select={select}
            pageSize={PAGE_SIZE}
            empty={empty}
        />
    );
}

/** The columns, every one sorting. */
function groupColumns(nodes: readonly NodeInfo[]): Column<Group>[] {
    const names = (ids: readonly number[]) => <NodeNames ids={ids} nodes={nodes} />;
    const leader = (g: Group) =>
        g.leader === null || g.leader === undefined ? "None" : nodeName(g.leader, nodes);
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
            sortValue: leader,
            cell: (g) => (g.leader === null || g.leader === undefined ? "None" : names([g.leader])),
        },
        {
            key: "voters",
            header: "Voters",
            sortValue: (g) => g.voters.length,
            cell: (g) => names(g.voters),
        },
        {
            key: "learners",
            header: "Learners",
            sortValue: (g) => g.learners.length,
            cell: (g) => names(g.learners),
        },
        {
            key: "topics",
            header: "Topics",
            numeric: true,
            sortValue: (g) => g.topicCount,
            cell: (g) => count(g.topicCount),
        },
        {
            key: "log",
            header: "Log size",
            numeric: true,
            sortValue: (g) => g.txlogBytes,
            cell: (g) => size(g.txlogBytes),
        },
        { key: "placement", header: "Placement", sortValue: placement, cell: placement },
        {
            key: "state",
            header: "State",
            sortValue: stateRank,
            cell: (g) => <GroupState group={g} />,
        },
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
export function placement(g: Group): string {
    const parts: string[] = [];

    if (g.zoneFilter !== null && g.zoneFilter !== undefined) {
        parts.push(`zone ${g.zoneFilter}`);
    }

    for (const tag of g.tagFilters) {
        parts.push(`tag ${tag}`);
    }

    return parts.length === 0 ? "None" : parts.join(", ");
}

/** The worst first: degraded, then a leader moving, then OK. */
function stateRank(g: Group): number {
    if (g.degraded) {
        return 0;
    }

    return g.transferRunning ? 1 : 2;
}

/** Degraded or OK, and Leader moving while a leader transfer runs. */
export function GroupState({ group }: { group: Group }) {
    return (
        <span className={styles.inline}>
            {group.degraded ? (
                <Badge tone="warning">Degraded</Badge>
            ) : (
                <Badge tone="success">OK</Badge>
            )}
            {group.transferRunning && <Badge tone="info">Leader moving</Badge>}
        </span>
    );
}
