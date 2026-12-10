import { useState, type ReactNode } from "react";
import type { HealthState } from "../api/values";
import { Badge } from "../components/Badge/Badge";
import { Button } from "../components/Button/Button";
import { Dialog } from "../components/Dialog/Dialog";
import { ErrorState } from "../components/ErrorState/ErrorState";
import { SectionLoader } from "../components/Loader/Loader";
import { Table, type Column } from "../components/Table/Table";
import { useCluster, type ClusterDetail } from "../clusters/queries";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { healthOf, isSeed, reasonText, reportAge } from "./format";
import { useNodeHealth, type NodeInfo } from "./queries";

interface NodesTableProps {
    title: string;
    description?: ReactNode;
    actions?: ReactNode;
    nodes: readonly NodeInfo[];
    /** The quiet line when there are no rows. */
    empty?: ReactNode;
}

/**
 * The cluster's nodes, each named by its address (the server's ids are long random numbers, shown
 * apart): role (seed when the UI dials its address), whether it answered, its health and its last
 * report's age. A node that is not OK opens why, asked of that node.
 */
export function NodesTable({ title, description, actions, nodes, empty }: NodesTableProps) {
    const { cluster } = useClusterView();
    // What the UI stores: its seeds. No cluster call; until it answers, no node is marked a seed.
    const stored = useCluster(cluster.id).data;
    const [why, setWhy] = useState<NodeInfo | null>(null);
    return (
        <>
            <Table
                title={title}
                description={description}
                actions={actions}
                columns={columns(stored, setWhy)}
                rows={nodes}
                rowKey={(n) => String(n.id)}
                sort={{ column: "node", direction: "ascending" }}
                empty={empty}
            />
            {why !== null && (
                <NodeHealthDialog
                    node={why}
                    onClose={() => {
                        setWhy(null);
                    }}
                />
            )}
        </>
    );
}

function columns(
    stored: ClusterDetail | undefined,
    onWhy: (node: NodeInfo) => void,
): Column<NodeInfo>[] {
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
            cell: (n) => (
                <span className={styles.inline}>
                    {n.voting ? "Voting" : "Read-only"}
                    {stored !== undefined && isSeed(n, stored) && <Badge>Seed</Badge>}
                </span>
            ),
        },
        {
            key: "answering",
            header: "Answering",
            cell: (n) => (n.answering ? "Yes" : "No"),
        },
        {
            key: "health",
            header: "Health",
            sortValue: (n) => healthOf(n.health).name,
            cell: (n) => <HealthCell node={n} onWhy={onWhy} />,
        },
        {
            key: "report",
            header: "Last report",
            sortValue: (n) => n.healthReportAgeMs ?? Number.MAX_SAFE_INTEGER,
            cell: (n) => reportAge(n.healthReportAgeMs),
        },
    ];
}

function HealthCell({ node, onWhy }: { node: NodeInfo; onWhy: (node: NodeInfo) => void }) {
    const health = healthOf(node.health);
    return (
        <span className={styles.inline}>
            <Badge tone={health.tone}>{health.name}</Badge>
            {(node.health as HealthState) !== "ok" && (
                <Button
                    variant="ghost"
                    small
                    onClick={() => {
                        onWhy(node);
                    }}
                >
                    Why
                </Button>
            )}
        </span>
    );
}

/** Why a node is not OK: its own report, asked of that node alone. */
function NodeHealthDialog({ node, onClose }: { node: NodeInfo; onClose: () => void }) {
    const { cluster } = useClusterView();
    const health = useNodeHealth(cluster.id, node.id, true);
    return (
        <Dialog
            open
            onOpenChange={(open) => {
                if (!open) {
                    onClose();
                }
            }}
            title={`${node.address} health`}
            actions={<Button onClick={onClose}>Close</Button>}
        >
            {health.isPending && <SectionLoader label="Asking the node" />}
            {health.isError && (
                <ErrorState
                    error={health.error}
                    onRetry={() => void health.refetch()}
                    retrying={health.isFetching}
                />
            )}
            {health.isSuccess && (
                <div className={styles.page}>
                    <p className={styles.health}>
                        <Badge tone={healthOf(health.data.state).tone}>
                            {healthOf(health.data.state).name}
                        </Badge>
                        <span className={styles.subtle}>ID {String(node.id)}</span>
                    </p>
                    {health.data.reasons.length === 0 && health.data.unknownReasonBits === 0 ? (
                        <p className={styles.muted}>The node gave no reason.</p>
                    ) : (
                        <ul className={styles.reasons}>
                            {health.data.reasons.map((r) => (
                                <li key={r}>{reasonText(r)}</li>
                            ))}
                            {health.data.unknownReasonBits !== 0 && (
                                <li>Other reasons this version of Ratchet UI does not know.</li>
                            )}
                        </ul>
                    )}
                </div>
            )}
        </Dialog>
    );
}
