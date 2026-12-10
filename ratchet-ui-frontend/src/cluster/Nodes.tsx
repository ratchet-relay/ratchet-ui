import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { NodesTable } from "./NodesTable";
import { PageHead } from "./PageHead";
import { useNodes, type NodeInfo } from "./queries";
import { Reading } from "./Reading";
import { Refresh } from "./Refresh";
import { mayRead, WITHHELD } from "./rights";

/** The cluster's nodes (the canvas's Nodes, its actions left for F6). */
export function Nodes() {
    const { cluster, me } = useClusterView();
    const allowed = mayRead(me, "nodes");
    const nodes = useNodes(cluster.id, allowed);
    return (
        <div className={styles.page}>
            <PageHead title="Nodes" actions={<Refresh queries={allowed ? [nodes] : []} />} />
            <Reading
                query={nodes}
                allowed={allowed}
                loading="Loading nodes"
                withheld={<NodesTable title="Members" nodes={[]} empty={WITHHELD.nodes} />}
            >
                {(n) => (
                    <NodesTable
                        title="Members"
                        description={members(n.nodes)}
                        nodes={n.nodes}
                        empty="The cluster listed no nodes."
                    />
                )}
            </Reading>
        </div>
    );
}

/** "4 voting · 1 read-only". */
function members(nodes: readonly NodeInfo[]): string {
    const voting = nodes.filter((n) => n.voting).length;
    return `${String(voting)} voting · ${String(nodes.length - voting)} read-only`;
}
