import { Link } from "react-router";
import type { HealthState } from "../api/values";
import { moment } from "../account/dates";
import { Badge } from "../components/Badge/Badge";
import { Card } from "../components/Card/Card";
import { KeyValue } from "../components/KeyValue/KeyValue";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { healthOf } from "./format";
import { GroupsTable } from "./GroupsTable";
import { NodesTable } from "./NodesTable";
import { PageHead } from "./PageHead";
import { useGroups, useHealth, type ClusterHealth, type Me } from "./queries";
import { Reading } from "./Reading";
import { Refresh } from "./Refresh";
import { mayRead, rightsLine, WITHHELD } from "./rights";

/**
 * A cluster at a glance (the canvas's Main, its actions left for F6): health and the nodes, the
 * data groups, and the user's own rights. A section the certificate may not read stays, empty, with
 * one quiet line why.
 */
export function Overview() {
    const { cluster, me } = useClusterView();
    const base = `/c/${String(cluster.id)}`;
    const readsHealth = mayRead(me, "health");
    const readsGroups = mayRead(me, "groups");
    const health = useHealth(cluster.id, readsHealth);
    const groups = useGroups(cluster.id, readsGroups);
    const ran = [...(readsHealth ? [health] : []), ...(readsGroups ? [groups] : [])];
    return (
        <div className={styles.page}>
            <PageHead title="Overview" actions={<Refresh queries={ran} />} />
            <Reading
                query={health}
                allowed={readsHealth}
                loading="Loading nodes"
                withheld={<NodesTable title="Nodes" nodes={[]} empty={WITHHELD.nodes} />}
            >
                {(h) => (
                    <NodesTable
                        title="Nodes"
                        description={<HealthLine health={h} />}
                        actions={<Link to={`${base}/nodes`}>All nodes</Link>}
                        nodes={h.nodes}
                        empty="The cluster listed no nodes."
                    />
                )}
            </Reading>
            <Reading
                query={groups}
                allowed={readsGroups}
                loading="Loading groups"
                withheld={
                    <GroupsTable title="Groups" groups={[]} nodes={[]} empty={WITHHELD.groups} />
                }
            >
                {(g) => (
                    <GroupsTable
                        title="Groups"
                        actions={<Link to={`${base}/groups`}>All groups</Link>}
                        groups={g.groups}
                        nodes={health.data?.nodes ?? []}
                        empty="The cluster listed no data groups."
                    />
                )}
            </Reading>
            <YourRights me={me} acls={`${base}/acls`} />
        </div>
    );
}

/** The worst node's state, and how many nodes are OK: "Degraded · 4 of 5 nodes OK". */
function HealthLine({ health }: { health: ClusterHealth }) {
    const worst = healthOf(health.worst);
    const ok = health.nodes.filter((n) => (n.health as HealthState) === "ok").length;
    return (
        <span className={styles.inline}>
            <Badge tone={worst.tone}>{worst.name}</Badge>
            {String(ok)} of {String(health.nodes.length)} nodes OK
        </span>
    );
}

/** The user's rights on the cluster as last read, with their own ACL records. */
function YourRights({ me, acls }: { me: Me; acls: string }) {
    return (
        <Card
            title="Your rights"
            description={rightsLine(me)}
            actions={<Link to={acls}>ACLs</Link>}
        >
            <KeyValue
                rows={[
                    ["Principal", <span className={styles.mono}>{me.principal}</span>],
                    ["Admin", me.admin ? "Admin on *: full rights on this cluster" : "No"],
                    ["Monitor", me.monitor ? "Yes" : "No"],
                    ["ACL records", <Records me={me} />],
                    ["Checked", checked(me)],
                ]}
            />
        </Card>
    );
}

function Records({ me }: { me: Me }) {
    if (me.rules.length === 0) {
        return <span className={styles.muted}>None name you</span>;
    }

    return (
        <ul className={styles.reasons}>
            {me.rules.map((r) => (
                <li key={`${r.principal} ${r.topic}`} className={styles.mono}>
                    {r.principal} · {r.topic} · {r.actions.join(", ")}
                </li>
            ))}
        </ul>
    );
}

function checked(me: Me): string {
    const at = moment(me.checkedAt);
    return me.tableVersion === null || me.tableVersion === undefined
        ? at
        : `${at} · ACL table version ${String(me.tableVersion)}`;
}
