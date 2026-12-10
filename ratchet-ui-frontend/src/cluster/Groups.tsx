import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { GroupsTable } from "./GroupsTable";
import { PageHead } from "./PageHead";
import { useGroups, useNodes } from "./queries";
import { Reading } from "./Reading";
import { Refresh } from "./Refresh";
import { mayRead, WITHHELD } from "./rights";

const ABOUT = "A group is a set of nodes that stores its topics together.";

/** The cluster's data groups (the canvas's Groups, leader transfer left for F6). */
export function Groups() {
    const { cluster, me } = useClusterView();
    const allowed = mayRead(me, "groups");
    const groups = useGroups(cluster.id, allowed);
    // To name the groups' nodes by address; without the right, they keep their ids.
    const readsNodes = mayRead(me, "nodes");
    const nodes = useNodes(cluster.id, readsNodes);
    const ran = [...(allowed ? [groups] : []), ...(readsNodes ? [nodes] : [])];
    return (
        <div className={styles.page}>
            <PageHead title="Groups" actions={<Refresh queries={ran} />} />
            <Reading
                query={groups}
                allowed={allowed}
                loading="Loading groups"
                withheld={
                    <GroupsTable
                        title="Data groups"
                        description={ABOUT}
                        groups={[]}
                        nodes={[]}
                        empty={WITHHELD.groups}
                    />
                }
            >
                {(g) => (
                    <GroupsTable
                        title="Data groups"
                        description={ABOUT}
                        groups={g.groups}
                        nodes={nodes.data?.nodes ?? []}
                        empty="The cluster listed no data groups."
                    />
                )}
            </Reading>
        </div>
    );
}
