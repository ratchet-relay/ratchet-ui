import type { ReactNode } from "react";
import { useNavigate } from "react-router";
import { Badge } from "../components/Badge/Badge";
import { Table, type Column, type Sort } from "../components/Table/Table";
import { useCluster, type ClusterDetail } from "../clusters/queries";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { healthOf, isSeed, reportAge } from "./format";
import type { NodeInfo } from "./queries";

/** Rows a page in the cluster pages' tables. */
export const PAGE_SIZE = 10;

/** The order a nodes table starts in where the page names none: by address. */
const BY_ADDRESS: Sort = { column: "node", direction: "ascending" };

interface NodesTableProps {
    title: string;
    description?: ReactNode;
    actions?: ReactNode;
    nodes: readonly NodeInfo[];
    /** The order shown first; by address when left out. */
    sort?: Sort;
    /** The quiet line when there are no rows. */
    empty?: ReactNode;
}

/**
 * The cluster's nodes, each named by its address (the server's ids are long random numbers, shown
 * apart): role (seed when the UI dials its address), whether it answered, its health and its last
 * report's age. Every column sorts; Health puts the worst first. A row opens the node's page, which
 * also says why a node is not OK.
 */
export function NodesTable(props: NodesTableProps) {
    const { title, description, actions, nodes, sort = BY_ADDRESS, empty } = props;
    const { cluster } = useClusterView();
    const navigate = useNavigate();
    // What the UI stores: its seeds. No cluster call; until it answers, no node is marked a seed.
    const stored = useCluster(cluster.id).data;
    return (
        <Table
            title={title}
            description={description}
            actions={actions}
            columns={nodeColumns(stored)}
            rows={nodes}
            rowKey={(n) => String(n.id)}
            onRowClick={(n) => void navigate(`/c/${String(cluster.id)}/nodes/${String(n.id)}`)}
            sort={sort}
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
            cell: (n) => <span className={styles.mono}>{n.address}</span>,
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
            key: "answering",
            header: "Answering",
            sortValue: (n) => (n.answering ? 1 : 0),
            cell: (n) => (n.answering ? "Yes" : "No"),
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
