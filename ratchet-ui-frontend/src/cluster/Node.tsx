import { Link, useParams } from "react-router";
import { Badge } from "../components/Badge/Badge";
import { ButtonLink } from "../components/Button/Button";
import { Card } from "../components/Card/Card";
import { EmptyState } from "../components/EmptyState/EmptyState";
import { KeyValue } from "../components/KeyValue/KeyValue";
import { MenuLink, RowMenu } from "../components/Menu/Menu";
import { Table, type Column } from "../components/Table/Table";
import { useCluster } from "../clusters/queries";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { healthOf, isSeed, nodeName, reportAge } from "./format";
import { groupPath, GroupState, topicsPath } from "./GroupsTable";
import { HealthReport } from "./NodeHealthReport";
import { PAGE_SIZE } from "./NodesTable";
import { PageHead } from "./PageHead";
import { useGroups, useNodes, type Group, type NodeInfo } from "./queries";
import { Reading } from "./Reading";
import { Refresh } from "./Refresh";
import { mayRead, WITHHELD } from "./rights";

/** A node's part in a group. */
type GroupRole = "Leader" | "Voter" | "Learner" | "Member";

/**
 * One node (from the Nodes and Overview tables): what the cluster lists for it, its own health
 * report with the reasons it is not OK, and the data groups it belongs to.
 */
export function Node() {
    const { cluster, me } = useClusterView();
    const nodeId = Number(useParams().nodeId);
    const base = `/c/${String(cluster.id)}`;
    const allowed = mayRead(me, "nodes");
    const nodes = useNodes(cluster.id, allowed);
    const readsGroups = mayRead(me, "groups");
    const groups = useGroups(cluster.id, readsGroups);
    const ran = [...(allowed ? [nodes] : []), ...(readsGroups ? [groups] : [])];
    const node = nodes.data?.nodes.find((n) => n.id === nodeId);
    const head = (
        <PageHead
            title={node?.address ?? `Node ${String(nodeId)}`}
            parent={{ label: "Nodes", to: `${base}/nodes` }}
            actions={<Refresh queries={ran} />}
        />
    );

    if (nodes.isSuccess && node === undefined) {
        return (
            <div className={styles.page}>
                {head}
                <EmptyState
                    size="page"
                    title={`No node ${String(nodeId)}`}
                    text={`${cluster.name} lists no node with this ID.`}
                    action={<ButtonLink to={`${base}/nodes`}>All nodes</ButtonLink>}
                />
            </div>
        );
    }

    return (
        <div className={styles.page}>
            {head}
            <Reading
                query={nodes}
                allowed={allowed}
                loading="Loading the node"
                withheld={
                    <Card title="Details">
                        <p className={styles.muted}>{WITHHELD.nodes}</p>
                    </Card>
                }
            >
                {() =>
                    node !== undefined && (
                        <>
                            <div className={styles.columns}>
                                <Details node={node} />
                                <Card title="Health report">
                                    {mayRead(me, "health") ? (
                                        <HealthReport node={node} />
                                    ) : (
                                        <p className={styles.muted}>{WITHHELD.health}</p>
                                    )}
                                </Card>
                            </div>
                            <Reading
                                query={groups}
                                allowed={readsGroups}
                                loading="Loading groups"
                                withheld={
                                    <NodeGroups
                                        node={node}
                                        groups={[]}
                                        nodes={[]}
                                        base={base}
                                        empty={WITHHELD.groups}
                                    />
                                }
                            >
                                {(g) => (
                                    <NodeGroups
                                        node={node}
                                        groups={g.groups}
                                        nodes={nodes.data?.nodes ?? []}
                                        base={base}
                                        empty="The node is in no data group."
                                    />
                                )}
                            </Reading>
                        </>
                    )
                }
            </Reading>
        </div>
    );
}

/** What the cluster lists for the node. */
function Details({ node }: { node: NodeInfo }) {
    const { cluster } = useClusterView();
    const stored = useCluster(cluster.id).data;
    const health = healthOf(node.health);
    return (
        <Card title="Details">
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
                    ["Answering", node.answering ? "Yes" : "No"],
                    ["Health", <Badge tone={health.tone}>{health.name}</Badge>],
                    ["Last report", reportAge(node.healthReportAgeMs)],
                ]}
            />
        </Card>
    );
}

interface NodeGroupsProps {
    node: NodeInfo;
    groups: readonly Group[];
    nodes: readonly NodeInfo[];
    /** The cluster's pages' base address. */
    base: string;
    empty: string;
}

/** The data groups the node belongs to, and its part in each. */
function NodeGroups({ node, groups, nodes, base, empty }: NodeGroupsProps) {
    const rows = groups.filter((g) => roleIn(g, node.id) !== null);
    const menu = (g: Group) => (
        <RowMenu name={g.name}>
            <MenuLink to={groupPath(base, g.name)}>Open</MenuLink>
            {g.topicCount > 0 && <MenuLink to={topicsPath(base, g.name)}>Show topics</MenuLink>}
        </RowMenu>
    );
    const columns: Column<Group>[] = [
        {
            key: "group",
            header: "Group",
            sortValue: (g) => g.name,
            cell: (g) => <Link to={groupPath(base, g.name)}>{g.name}</Link>,
        },
        {
            key: "role",
            header: "Role here",
            sortValue: (g) => roleIn(g, node.id) ?? "",
            cell: (g) => roleIn(g, node.id),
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
    return (
        <Table
            title="Groups"
            description="The data groups this node belongs to."
            columns={columns}
            rows={rows}
            rowKey={(g) => g.name}
            rowMenu={menu}
            sort={{ column: "group", direction: "ascending" }}
            pageSize={PAGE_SIZE}
            empty={empty}
        />
    );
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
