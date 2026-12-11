import { Link, useNavigate } from "react-router";
import { Badge } from "../components/Badge/Badge";
import { Card } from "../components/Card/Card";
import { KeyValue } from "../components/KeyValue/KeyValue";
import { Table, type Column } from "../components/Table/Table";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { countKnown, hosted, NOT_HOSTED } from "./attention";
import { DetailPanel } from "./DetailPanel";
import { count, healthOf, nodeName } from "./format";
import { GroupState, LogReserved, OpenHere, placement } from "./GroupsTable";
import { PAGE_SIZE } from "./NodesTable";
import { nodePath, topicPath } from "./paths";
import { useTopics, type Group, type NodeInfo, type Topic } from "./queries";
import { Reading } from "./Reading";
import { mayListTopics, NO_TOPICS } from "./rights";
import { MessageCount, NotKnown } from "./Unsure";

/** A node of the group, its part in it, and what the cluster lists for it (when readable). */
interface Member {
    id: number;
    role: "Leader" | "Voter" | "Learner" | "Member";
    node: NodeInfo | undefined;
}

/** The order of the parts, for sorting. */
const ROLES: readonly Member["role"][] = ["Leader", "Voter", "Learner", "Member"];

interface GroupPanelProps {
    /** The chosen group's name, as the address has it. */
    name: string;
    /** The group, when the list holds it. */
    group: Group | undefined;
    /** The cluster's nodes, to name the group's by address; empty: by id. */
    nodes: readonly NodeInfo[];
    tab: string;
    onTab: (tab: string) => void;
    onClose: () => void;
}

/** The chosen group under the Groups list: its details, its nodes and its topics. */
export function GroupPanel({ name, group, nodes, tab, onTab, onClose }: GroupPanelProps) {
    if (group === undefined) {
        return (
            <Card title={`Group ${name}`}>
                <p className={styles.muted}>The cluster lists no data group by this name.</p>
            </Card>
        );
    }

    const tabs = [
        { value: "details", label: "Details", content: <Details group={group} nodes={nodes} /> },
        { value: "nodes", label: "Nodes", content: <Members group={group} nodes={nodes} /> },
        {
            value: "topics",
            label: "Topics",
            content: <GroupTopics group={group} nodes={nodes} />,
        },
    ];
    return (
        <DetailPanel
            title={`Group ${group.name}`}
            tabs={tabs}
            tab={tab}
            onTab={onTab}
            onClose={onClose}
        />
    );
}

interface GroupProps {
    group: Group;
    nodes: readonly NodeInfo[];
}

/** What the cluster lists for the group; its leader opens in Nodes. */
function Details({ group, nodes }: GroupProps) {
    return (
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
                ["Leader", <Leader group={group} nodes={nodes} />],
                ["Topics", count(group.topicCount)],
                ["Log reserved", hosted(group) ? <LogReserved group={group} /> : <NotKnown />],
                ["Placement", placement(group)],
            ]}
        />
    );
}

/** The group's leader, a link to it in Nodes; None, or Not known from a node not running it. */
function Leader({ group, nodes }: GroupProps) {
    const { cluster } = useClusterView();
    const leader = group.leader;

    if (!hosted(group)) {
        return <NotKnown />;
    }

    if (leader === null || leader === undefined) {
        return "None";
    }

    return (
        <Link className={styles.mono} to={nodePath(`/c/${String(cluster.id)}`, leader)}>
            {nodeName(leader, nodes)}
        </Link>
    );
}

/** The group's nodes: each node once, under its biggest part. */
function members(group: Group, nodes: readonly NodeInfo[]): Member[] {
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

function memberRole(group: Group, id: number): Member["role"] {
    if (group.leader === id) {
        return "Leader";
    }

    if (group.voters.includes(id)) {
        return "Voter";
    }

    return group.learners.includes(id) ? "Learner" : "Member";
}

/** The group's nodes, the leader first; a row opens the node in Nodes. */
function Members({ group, nodes }: GroupProps) {
    const { cluster } = useClusterView();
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
            key: "open",
            header: "Group here",
            sortValue: (m) => (group.membersNotOpen.includes(m.id) ? 0 : 1),
            cell: (m) => <OpenHere group={group} id={m.id} />,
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
    ];
    return (
        <Table
            title="Nodes"
            description="The nodes that hold this group's data."
            columns={columns}
            rows={hosted(group) ? members(group, nodes) : []}
            rowKey={(m) => String(m.id)}
            onRowClick={(m) => void navigate(nodePath(`/c/${String(cluster.id)}`, m.id))}
            sort={{ column: "role", direction: "ascending" }}
            pageSize={PAGE_SIZE}
            empty={hosted(group) ? "The group has no nodes." : NOT_HOSTED}
        />
    );
}

/** The topic columns; a 0 that may come from a node not running the group is "0?". */
function topicColumns(group: Group, nodes: readonly NodeInfo[]): Column<Topic>[] {
    const known = (t: Topic) => countKnown(t, { groups: [group], nodes });
    return [
        ...TOPIC_COLUMNS,
        {
            key: "messages",
            header: "Messages",
            numeric: true,
            sortValue: (t) => t.messageCount,
            cell: (t) => <MessageCount topic={t} known={known(t)} />,
        },
    ];
}

const TOPIC_COLUMNS: readonly Column<Topic>[] = [
    {
        key: "name",
        header: "Name",
        sortValue: (t) => t.name,
        cell: (t) => <span className={styles.mono}>{t.name}</span>,
    },
    {
        key: "partitions",
        header: "Partitions",
        numeric: true,
        sortValue: (t) => t.partitions,
        cell: (t) => count(t.partitions),
    },
];

/** The group's topics the certificate may see; a row opens the topic. */
function GroupTopics({ group, nodes }: GroupProps) {
    const { cluster, me } = useClusterView();
    const navigate = useNavigate();
    const allowed = mayListTopics(me);
    const topics = useTopics(cluster.id, allowed);
    const table = (rows: readonly Topic[], empty: string) => (
        <Table
            title="Topics"
            description="The topics in this group that your certificate can see."
            columns={topicColumns(group, nodes)}
            rows={rows.filter((t) => t.group === group.name)}
            rowKey={(t) => t.name}
            onRowClick={(t) => void navigate(topicPath(`/c/${String(cluster.id)}`, t.name))}
            sort={{ column: "name", direction: "ascending" }}
            pageSize={PAGE_SIZE}
            empty={empty}
        />
    );
    return (
        <Reading
            query={topics}
            allowed={allowed}
            loading="Loading topics"
            withheld={table([], NO_TOPICS)}
        >
            {(t) => table(t.topics, "No topic in this group that your certificate can see.")}
        </Reading>
    );
}
