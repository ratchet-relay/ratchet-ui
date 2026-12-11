import type { ReactNode } from "react";
import { Badge } from "../components/Badge/Badge";
import { Table, type Column, type Selection } from "../components/Table/Table";
import styles from "./cluster.module.css";
import { hosted } from "./attention";
import { count, nodeName, size } from "./format";
import { PAGE_SIZE } from "./NodesTable";
import type { Group, NodeInfo } from "./queries";
import { NotKnown } from "./Unsure";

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

/**
 * The columns, every one sorting. Leader, voters, learners and log reserved are "Not known" for a group
 * the answering node does not run, and sort below every known value.
 */
function groupColumns(nodes: readonly NodeInfo[]): Column<Group>[] {
    const names = (ids: readonly number[]) => <NodeNames ids={ids} nodes={nodes} />;
    const leader = (g: Group) =>
        g.leader === null || g.leader === undefined ? "None" : nodeName(g.leader, nodes);
    const known = (g: Group, cell: ReactNode) => (hosted(g) ? cell : <NotKnown />);
    const unknownLast = (g: Group, value: number) => (hosted(g) ? value : -1);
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
            sortValue: (g) => (hosted(g) ? leader(g) : ""),
            cell: (g) =>
                known(g, g.leader === null || g.leader === undefined ? "None" : names([g.leader])),
        },
        {
            key: "voters",
            header: "Voters",
            sortValue: (g) => unknownLast(g, g.voters.length),
            cell: (g) => known(g, names(g.voters)),
        },
        {
            key: "learners",
            header: "Learners",
            sortValue: (g) => unknownLast(g, g.learners.length),
            cell: (g) => known(g, names(g.learners)),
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
            header: "Log reserved",
            numeric: true,
            sortValue: (g) => unknownLast(g, g.txlogBytes),
            cell: (g) => known(g, <LogReserved group={g} />),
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

/** The worst first: degraded, then not known, then a leader moving, then OK. */
function stateRank(g: Group): number {
    if (g.degraded) {
        return 0;
    }

    if (!hosted(g)) {
        return 1;
    }

    return g.transferRunning ? 2 : 3;
}

/** Degraded, OK or Not known, and Leader moving while a leader transfer runs. */
export function GroupState({ group }: { group: Group }) {
    return (
        <span className={styles.inline}>
            <StateBadge group={group} />
            {group.transferRunning && <Badge tone="info">Leader moving</Badge>}
        </span>
    );
}

/**
 * Whether the group is open on one of its members: Not open when the member reported its copy
 * closed, lost or held out (`membersNotOpen`), so it does not serve the group.
 */
export function OpenHere({ group, id }: { group: Group; id: number }) {
    return group.membersNotOpen.includes(id) ? <Badge tone="warning">Not open</Badge> : "Open";
}

/** Degraded, OK, or "Not known" where the answering node does not run the group. */
function StateBadge({ group }: { group: Group }) {
    if (!hosted(group)) {
        return <NotKnown />;
    }

    return group.degraded ? (
        <Badge tone="warning">Degraded</Badge>
    ) : (
        <Badge tone="success">OK</Badge>
    );
}

/** Why the log figure is not the group's data, for a hover. */
export const LOG_RESERVED =
    "The space the group's transaction log files reserve on the answering node: whole files of txlog_file_bytes each, not the data the group holds.";

/** The group's log reserved, with what it is on hover. */
export function LogReserved({ group }: { group: Group }) {
    return <span title={LOG_RESERVED}>{size(group.txlogBytes)}</span>;
}
