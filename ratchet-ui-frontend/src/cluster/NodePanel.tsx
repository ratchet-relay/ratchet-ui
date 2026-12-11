import { useNavigate } from "react-router";
import { Badge } from "../components/Badge/Badge";
import { Card } from "../components/Card/Card";
import { KeyValue } from "../components/KeyValue/KeyValue";
import { Table, type Column } from "../components/Table/Table";
import { useCluster } from "../clusters/queries";
import styles from "./cluster.module.css";
import { hosted, plural } from "./attention";
import { useClusterView } from "./ClusterFrame";
import { DetailPanel } from "./DetailPanel";
import { healthOf, isSeed, nodeName, reportAge } from "./format";
import { GroupState, OpenHere } from "./GroupsTable";
import { HealthReport } from "./NodeHealthReport";
import { PAGE_SIZE } from "./NodesTable";
import { groupPath } from "./paths";
import { useGroups, useNodes, type Group, type NodeInfo } from "./queries";
import { Reading } from "./Reading";
import { mayRead, WITHHELD } from "./rights";

/** A node's part in a group. */
type GroupRole = "Leader" | "Voter" | "Learner" | "Member";

interface NodePanelProps {
    /** The chosen node's id, as the address has it. */
    id: string;
    /** The node, when the list holds it. */
    node: NodeInfo | undefined;
    tab: string;
    onTab: (tab: string) => void;
    onClose: () => void;
}

/** The chosen node under the Nodes list: its details, its own health report and its groups. */
export function NodePanel({ id, node, tab, onTab, onClose }: NodePanelProps) {
    const { me } = useClusterView();

    if (node === undefined) {
        return (
            <Card title={`Node ${id}`}>
                <p className={styles.muted}>The cluster lists no node with this ID.</p>
            </Card>
        );
    }

    const tabs = [
        { value: "details", label: "Details", content: <Details node={node} /> },
        {
            value: "health",
            label: "Health",
            content: mayRead(me, "health") ? (
                <HealthReport node={node} />
            ) : (
                <p className={styles.muted}>{WITHHELD.health}</p>
            ),
        },
        { value: "groups", label: "Groups", content: <NodeGroups node={node} /> },
    ];
    return (
        <DetailPanel
            title={`Node ${node.address}`}
            tabs={tabs}
            tab={tab}
            onTab={onTab}
            onClose={onClose}
        />
    );
}

/** What the cluster lists for the node. */
function Details({ node }: { node: NodeInfo }) {
    const { cluster } = useClusterView();
    const stored = useCluster(cluster.id).data;
    const health = healthOf(node.health);
    return (
        <KeyValue
            rows={[
                ["Address", <span className={styles.mono}>{node.address}</span>],
                ["ID", <span className={styles.mono}>{String(node.id)}</span>],
                [
                    "Role",
                    <span className={styles.inline}>
                        {node.voting ? "Voting member" : "Read-only"}
                        {stored !== undefined && isSeed(node, stored) && <Badge>Seed</Badge>}
                    </span>,
                ],
                ["Health", <Badge tone={health.tone}>{health.name}</Badge>],
                ["Last report", reportAge(node.healthReportAgeMs)],
            ]}
        />
    );
}

/** The data groups the node belongs to, and its part in each; a row opens the group. */
function NodeGroups({ node }: { node: NodeInfo }) {
    const { cluster, me } = useClusterView();
    const navigate = useNavigate();
    const allowed = mayRead(me, "groups");
    const groups = useGroups(cluster.id, allowed);
    const nodes = useNodes(cluster.id, mayRead(me, "nodes")).data?.nodes ?? [];
    const base = `/c/${String(cluster.id)}`;
    const table = (rows: readonly Group[], empty: string) => (
        <Table
            title="Groups"
            description={belongsTo(rows)}
            columns={groupColumns(node, nodes)}
            rows={rows.filter((g) => roleIn(g, node.id) !== null)}
            rowKey={(g) => g.name}
            onRowClick={(g) => void navigate(groupPath(base, g.name))}
            sort={{ column: "group", direction: "ascending" }}
            pageSize={PAGE_SIZE}
            empty={empty}
        />
    );
    return (
        <Reading
            query={groups}
            allowed={allowed}
            loading="Loading groups"
            withheld={table([], WITHHELD.groups)}
        >
            {(g) => table(g.groups, "The node is in no data group.")}
        </Reading>
    );
}

/** The tab's description, saying which groups could not be placed: their members are not known. */
function belongsTo(groups: readonly Group[]): string {
    const lacking = groups.filter((g) => !hosted(g)).length;
    const about = "The data groups this node belongs to.";

    if (lacking === 0) {
        return about;
    }

    const them = plural(lacking, "group is", "groups are");
    return `${about} ${them} left out: the node that answered does not run ${lacking === 1 ? "it" : "them"}, so ${lacking === 1 ? "its" : "their"} members are not known.`;
}

function groupColumns(node: NodeInfo, nodes: readonly NodeInfo[]): Column<Group>[] {
    return [
        { key: "group", header: "Group", sortValue: (g) => g.name, cell: (g) => g.name },
        {
            key: "role",
            header: "Role here",
            sortValue: (g) => roleIn(g, node.id) ?? "",
            cell: (g) => roleIn(g, node.id),
        },
        {
            key: "open",
            header: "Group here",
            sortValue: (g) => (g.membersNotOpen.includes(node.id) ? 0 : 1),
            cell: (g) => <OpenHere group={g} id={node.id} />,
        },
        {
            key: "leader",
            header: "Leader",
            sortValue: (g) => leaderName(g, nodes),
            cell: (g) => <span className={styles.mono}>{leaderName(g, nodes)}</span>,
        },
        {
            key: "state",
            header: "State",
            sortValue: (g) => (g.degraded ? 0 : 1),
            cell: (g) => <GroupState group={g} />,
        },
    ];
}

/** The node's part in a group; null when it has none. */
function roleIn(g: Group, id: number): GroupRole | null {
    if (g.leader === id) {
        return "Leader";
    }

    if (g.voters.includes(id)) {
        return "Voter";
    }

    if (g.learners.includes(id)) {
        return "Learner";
    }

    return g.members.includes(id) ? "Member" : null;
}

function leaderName(g: Group, nodes: readonly NodeInfo[]): string {
    return g.leader === null || g.leader === undefined ? "None" : nodeName(g.leader, nodes);
}
