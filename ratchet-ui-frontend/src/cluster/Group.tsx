import { Link, useNavigate, useParams } from "react-router";
import { Badge } from "../components/Badge/Badge";
import { ButtonLink } from "../components/Button/Button";
import { Card } from "../components/Card/Card";
import { EmptyState } from "../components/EmptyState/EmptyState";
import { KeyValue } from "../components/KeyValue/KeyValue";
import { Table, type Column } from "../components/Table/Table";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { count, healthOf, nodeName, size } from "./format";
import { GroupState, placement, topicsPath } from "./GroupsTable";
import { PAGE_SIZE } from "./NodesTable";
import { PageHead } from "./PageHead";
import { useGroups, useNodes, type Group as GroupInfo, type NodeInfo } from "./queries";
import { Reading } from "./Reading";
import { Refresh } from "./Refresh";
import { mayRead, WITHHELD } from "./rights";

/** A node of the group, its part in it, and what the cluster lists for it (when readable). */
interface Member {
    id: number;
    role: "Leader" | "Voter" | "Learner" | "Member";
    node: NodeInfo | undefined;
}

/** The order of the parts, for sorting. */
const ROLES: readonly Member["role"][] = ["Leader", "Voter", "Learner", "Member"];

/**
 * One data group (from the Groups and Overview tables): its leader, state, size and placement, its
 * topics, and its nodes with their part in it and their health.
 */
export function Group() {
    const { cluster, me } = useClusterView();
    const name = useParams().name ?? "";
    const base = `/c/${String(cluster.id)}`;
    const allowed = mayRead(me, "groups");
    const groups = useGroups(cluster.id, allowed);
    // To name the group's nodes by address; without the right, they keep their ids.
    const readsNodes = mayRead(me, "nodes");
    const nodes = useNodes(cluster.id, readsNodes);
    const ran = [...(allowed ? [groups] : []), ...(readsNodes ? [nodes] : [])];
    const group = groups.data?.groups.find((g) => g.name === name);
    const known = nodes.data?.nodes ?? [];
    const head = (
        <PageHead
            title={name}
            parent={{ label: "Groups", to: `${base}/groups` }}
            actions={<Refresh queries={ran} />}
        />
    );

    if (groups.isSuccess && group === undefined) {
        return (
            <div className={styles.page}>
                {head}
                <EmptyState
                    size="page"
                    title={`No group ${name}`}
                    text={`${cluster.name} lists no data group by this name.`}
                    action={<ButtonLink to={`${base}/groups`}>All groups</ButtonLink>}
                />
            </div>
        );
    }

    return (
        <div className={styles.page}>
            {head}
            <Reading
                query={groups}
                allowed={allowed}
                loading="Loading the group"
                withheld={
                    <Card title="Details">
                        <p className={styles.muted}>{WITHHELD.groups}</p>
                    </Card>
                }
            >
                {() =>
                    group !== undefined && (
                        <>
                            <Details group={group} nodes={known} base={base} />
                            <Members group={group} nodes={known} base={base} />
                        </>
                    )
                }
            </Reading>
        </div>
    );
}

interface GroupProps {
    group: GroupInfo;
    nodes: readonly NodeInfo[];
    /** The cluster's pages' base address. */
    base: string;
}

/** What the cluster lists for the group. */
function Details({ group, nodes, base }: GroupProps) {
    const leader = group.leader;
    return (
        <Card title="Details">
            <KeyValue
                rows={[
                    [
                        "Name",
                        <span className={styles.inline}>
                            {group.name}
                            {group.cluster && <Badge>Cluster</Badge>}
                            {group.default && <Badge>Default</Badge>}
                        </span>,
                    ],
                    ["State", <GroupState group={group} />],
                    [
                        "Leader",
                        leader === null || leader === undefined ? (
                            "None"
                        ) : (
                            <Link className={styles.mono} to={`${base}/nodes/${String(leader)}`}>
                                {nodeName(leader, nodes)}
                            </Link>
                        ),
                    ],
                    [
                        "Topics",
                        group.topicCount === 0 ? (
                            "None"
                        ) : (
                            <Link to={topicsPath(base, group.name)}>
                                {count(group.topicCount)} (show)
                            </Link>
                        ),
                    ],
                    ["Log size", size(group.txlogBytes)],
                    ["Placement", placement(group)],
                ]}
            />
        </Card>
    );
}

/** The group's nodes: each node once, under its biggest part. */
function members(group: GroupInfo, nodes: readonly NodeInfo[]): Member[] {
    const ids = [
        ...(group.leader === null || group.leader === undefined ? [] : [group.leader]),
        ...group.voters,
        ...group.learners,
        ...group.members,
    ];
    return [...new Set(ids)].map((id) => ({
        id,
        role: memberRole(group, id),
        node: nodes.find((n) => n.id === id),
    }));
}

function memberRole(group: GroupInfo, id: number): Member["role"] {
    if (group.leader === id) {
        return "Leader";
    }

    if (group.voters.includes(id)) {
        return "Voter";
    }

    return group.learners.includes(id) ? "Learner" : "Member";
}

/** The group's nodes, the leader first; a row opens the node's page. */
function Members({ group, nodes, base }: GroupProps) {
    const navigate = useNavigate();
    const name = (m: Member) => nodeName(m.id, nodes);
    const columns: Column<Member>[] = [
        {
            key: "node",
            header: "Node",
            sortValue: name,
            cell: (m) => <span className={styles.mono}>{name(m)}</span>,
        },
        {
            key: "role",
            header: "Role here",
            sortValue: (m) => ROLES.indexOf(m.role),
            cell: (m) => m.role,
        },
        {
            key: "health",
            header: "Health",
            sortValue: (m) => (m.node === undefined ? 99 : healthOf(m.node.health).rank),
            cell: (m) =>
                m.node === undefined ? (
                    "Not known"
                ) : (
                    <Badge tone={healthOf(m.node.health).tone}>
                        {healthOf(m.node.health).name}
                    </Badge>
                ),
        },
        {
            key: "answering",
            header: "Answering",
            sortValue: (m) => (m.node?.answering === true ? 1 : 0),
            cell: (m) => answering(m.node),
        },
    ];
    return (
        <Table
            title="Nodes"
            description="The nodes that hold this group's data."
            columns={columns}
            rows={members(group, nodes)}
            rowKey={(m) => String(m.id)}
            onRowClick={(m) => void navigate(`${base}/nodes/${String(m.id)}`)}
            sort={{ column: "role", direction: "ascending" }}
            pageSize={PAGE_SIZE}
            empty="The group has no nodes."
        />
    );
}

function answering(node: NodeInfo | undefined): string {
    if (node === undefined) {
        return "Not known";
    }

    return node.answering ? "Yes" : "No";
}
