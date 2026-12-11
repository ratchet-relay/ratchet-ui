import type { ReactNode } from "react";
import { Link } from "react-router";
import { Badge } from "../components/Badge/Badge";
import { MenuLink, RowMenu } from "../components/Menu/Menu";
import { Table, type Column } from "../components/Table/Table";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { count, nodeName, size } from "./format";
import { PAGE_SIZE } from "./NodesTable";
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

/**
 * The data groups, in the cluster's order (the cluster group, the default, then the rest) until a
 * heading sorts them. A group's name opens its page; its menu also opens Topics filtered to it.
 */
export function GroupsTable({
    title,
    description,
    actions,
    groups,
    nodes,
    empty,
}: GroupsTableProps) {
    const { cluster } = useClusterView();
    const base = `/c/${String(cluster.id)}`;
    const menu = (g: Group) => (
        <RowMenu name={g.name}>
            <MenuLink to={groupPath(base, g.name)}>Open</MenuLink>
            {g.topicCount > 0 && <MenuLink to={topicsPath(base, g.name)}>Show topics</MenuLink>}
        </RowMenu>
    );
    return (
        <Table
            title={title}
            description={description}
            actions={actions}
            columns={groupColumns(nodes, base)}
            rows={groups}
            rowKey={(g) => g.name}
            rowMenu={menu}
            pageSize={PAGE_SIZE}
            empty={empty}
        />
    );
}

/** A group's page, under the cluster's `base`. */
export function groupPath(base: string, name: string): string {
    return `${base}/groups/${encodeURIComponent(name)}`;
}

/** Topics filtered to a group, under the cluster's `base`. */
export function topicsPath(base: string, group: string): string {
    return `${base}/topics?${new URLSearchParams({ group }).toString()}`;
}

/** The columns, every one sorting; a group's name opens its page (under `base`). */
function groupColumns(nodes: readonly NodeInfo[], base: string): Column<Group>[] {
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
                    <Link to={groupPath(base, g.name)}>{g.name}</Link>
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
export function NodeNames({ ids, nodes }: { ids: readonly number[]; nodes: readonly NodeInfo[] }) {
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
