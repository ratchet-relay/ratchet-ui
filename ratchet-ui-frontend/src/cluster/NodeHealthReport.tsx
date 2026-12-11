import { Badge } from "../components/Badge/Badge";
import { ErrorState } from "../components/ErrorState/ErrorState";
import { SectionLoader } from "../components/Loader/Loader";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { healthOf, reasonText } from "./format";
import { useNodeHealth, type NodeInfo } from "./queries";

/**
 * A node's own health report, asked of that node alone: its state and why it is not OK. A node
 * that does not answer shows the call's error with Try again.
 */
export function HealthReport({ node }: { node: NodeInfo }) {
    const { cluster } = useClusterView();
    const health = useNodeHealth(cluster.id, node.id, true);

    if (health.isPending) {
        return <SectionLoader label="Asking the node" />;
    }

    if (health.isError) {
        return (
            <ErrorState
                error={health.error}
                onRetry={() => void health.refetch()}
                retrying={health.isFetching}
            />
        );
    }

    const state = healthOf(health.data.state);
    const none = health.data.reasons.length === 0 && health.data.unknownReasonBits === 0;
    return (
        <div className={styles.page}>
            <p className={styles.health}>
                <Badge tone={state.tone}>{state.name}</Badge>
                <span className={styles.subtle}>ID {String(node.id)}</span>
            </p>
            {none ? (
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
    );
}
