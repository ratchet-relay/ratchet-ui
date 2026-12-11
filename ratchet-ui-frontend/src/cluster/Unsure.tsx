import { NOT_HOSTED, NOT_KNOWN, zeroWhy, type TopicReads } from "./attention";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { count } from "./format";
import { useGroups, useNodes, type Topic } from "./queries";
import { mayRead } from "./rights";

/**
 * The groups and nodes, where the certificate may read them (monitor or admin on `*`): what tells
 * whether a topic's 0 stands. Undefined where not read.
 */
export function useGroupReads(): Pick<TopicReads, "groups" | "nodes"> {
    const { cluster, me } = useClusterView();
    const groups = useGroups(cluster.id, mayRead(me, "groups")).data;
    const nodes = useNodes(cluster.id, mayRead(me, "nodes")).data;
    return { groups: groups?.groups, nodes: nodes?.nodes };
}

/**
 * A topic's message count: the number where it stands, "0?" where the 0 may come from a node that
 * does not run the topic's group, with why on hover.
 */
export function MessageCount({ topic, known }: { topic: Topic; known: boolean }) {
    if (known) {
        return count(topic.messageCount);
    }

    return (
        <span className={styles.unsure} title={zeroWhy(topic)}>
            0?
        </span>
    );
}

/** "Not known" for a group value the answering node does not have, with why on hover. */
export function NotKnown() {
    return (
        <span className={styles.unsure} title={NOT_HOSTED}>
            {NOT_KNOWN}
        </span>
    );
}
