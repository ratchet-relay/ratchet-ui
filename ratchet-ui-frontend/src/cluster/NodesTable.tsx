import type { ReactNode } from "react";
import { Badge } from "../components/Badge/Badge";
import { Table, type Column, type Selection } from "../components/Table/Table";
import { useCluster, type ClusterDetail } from "../clusters/queries";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { healthOf, isSeed, reportAge } from "./format";
import type { NodeInfo } from "./queries";

/** Rows a page in the cluster pages' tables. */
export const PAGE_SIZE = 10;

interface NodesTableProps {
    description?: ReactNode;
    /** Filters over the rows. */
    toolbar?: ReactNode;
    nodes: readonly NodeInfo[];
    /** The chosen node, shown under the list. */
    select?: Selection<NodeInfo>;
    /** The quiet line when there are no rows. */
    empty?: ReactNode;
}

/**
 * The cluster's nodes, each named by its address (the server's ids are long random numbers, shown
 * apart): role (seed when the UI dials its address), whether it answered, its health and its last
 * report's age. Every column sorts, Health the worst first; it starts by address.
 */
export function NodesTable({ description, toolbar, nodes, select, empty }: NodesTableProps) {
    const { cluster } = useClusterView();
    // What the UI stores: its seeds. No cluster call; until it answers, no node is marked a seed.
    const stored = useCluster(cluster.id).data;
    return (
        <Table
            title="Nodes"
            description={description}
            toolbar={toolbar}
            columns={nodeColumns(stored)}
            rows={nodes}
            rowKey={(n) => String(n.id)}
            select={select}
            sort={{ column: "node", direction: "ascending" }}
            pageSize={PAGE_SIZE}
            empty={empty}
        />
    );
}

/** The columns, every one sorting. */
function nodeColumns(stored: ClusterDetail | undefined): Column<NodeInfo>[] {
    const role = (n: NodeInfo) => (n.voting ? "Voting" : "Read-only");
    const seed = (n: NodeInfo) => stored !== undefined && isSeed(n, stored);
    return [
        {
            key: "node",
            header: "Node",
            sortValue: (n) => n.address,
            cell: (n) => (
                <span className={styles.inline}>
                    <span className={styles.mono}>{n.address}</span>
                    {n.answering && (
                        <span title="The node this list came from">
                            <Badge tone="info">Answered</Badge>
                        </span>
                    )}
                </span>
            ),
        },
        {
            key: "id",
            header: "ID",
            numeric: true,
            sortValue: (n) => n.id,
            cell: (n) => <span className={styles.subtle}>{String(n.id)}</span>,
        },
        {
            key: "role",
            header: "Role",
            sortValue: (n) => `${role(n)} ${seed(n) ? "0" : "1"}`,
            cell: (n) => (
                <span className={styles.inline}>
                    {role(n)}
                    {seed(n) && <Badge>Seed</Badge>}
                </span>
            ),
        },
        {
            key: "health",
            header: "Health",
            sortValue: (n) => healthOf(n.health).rank,
            cell: (n) => <Badge tone={healthOf(n.health).tone}>{healthOf(n.health).name}</Badge>,
        },
        {
            key: "report",
            header: "Last report",
            sortValue: (n) => n.healthReportAgeMs ?? Number.MAX_SAFE_INTEGER,
            cell: (n) => reportAge(n.healthReportAgeMs),
        },
    ];
}
