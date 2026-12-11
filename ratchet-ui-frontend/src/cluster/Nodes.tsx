import { useState } from "react";
import { useSearchParams } from "react-router";
import type { HealthState } from "../api/values";
import { SelectField } from "../components/SelectField/SelectField";
import { TextField } from "../components/TextField/TextField";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { count } from "./format";
import { NodePanel } from "./NodePanel";
import { NodesTable } from "./NodesTable";
import { PageHead } from "./PageHead";
import { useNodes, type NodeInfo } from "./queries";
import { Reading } from "./Reading";
import { Refresh } from "./Refresh";
import { mayRead, WITHHELD } from "./rights";

/** The health filter's value in the address (`?health=`): nodes not OK. */
export const NOT_OK = "notOk";

/** Whether a node passes the health filter (empty: any node). */
function passes(n: NodeInfo, health: string): boolean {
    return health === NOT_OK ? (n.health as HealthState) !== "ok" : true;
}

/**
 * The cluster's nodes (the canvas's Nodes): the list, filtered by address or ID and by health, and
 * under it the chosen node (`?node=<id>`, so the address can be shared) with its details, its own
 * health report and its groups.
 */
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
                withheld={<NodesTable nodes={[]} empty={WITHHELD.nodes} />}
            >
                {(n) => <NodeList nodes={n.nodes} />}
            </Reading>
        </div>
    );
}

/** The list under its filters, and the chosen node's panel. */
function NodeList({ nodes }: { nodes: readonly NodeInfo[] }) {
    const [params, setParams] = useSearchParams();
    const [text, setText] = useState("");
    const [tab, setTab] = useState("details");
    const chosen = params.get("node");
    const asked = params.get("health");
    const health = asked === NOT_OK ? asked : "";
    const change = (name: string, value: string | null) => {
        const next = new URLSearchParams(params);

        if (value === null || value === "") {
            next.delete(name);
        } else {
            next.set(name, value);
        }

        setParams(next, { replace: true });
    };
    const needle = text.trim().toLowerCase();
    const shown = nodes.filter(
        (n) =>
            (n.address.toLowerCase().includes(needle) || String(n.id).includes(needle)) &&
            passes(n, health),
    );
    const toolbar = (
        <>
            <TextField
                label="Find"
                type="search"
                placeholder="Address or ID"
                value={text}
                onChange={(e) => {
                    setText(e.target.value);
                }}
            />
            <SelectField
                label="Health"
                value={health}
                options={[
                    ["", "Any"],
                    [NOT_OK, "Not OK"],
                ]}
                onChange={(e) => {
                    change("health", e.target.value);
                }}
            />
        </>
    );
    const node = chosen === null ? undefined : nodes.find((n) => String(n.id) === chosen);
    return (
        <>
            <NodesTable
                description={described(nodes, shown)}
                toolbar={toolbar}
                nodes={shown}
                select={{
                    selected: chosen,
                    onSelect: (n) => {
                        change("node", String(n.id));
                    },
                    label: (n) => n.address,
                }}
                empty={
                    shown.length === nodes.length
                        ? "The cluster listed no nodes."
                        : "No node matches the filters."
                }
            />
            {chosen !== null && (
                <NodePanel
                    id={chosen}
                    node={node}
                    tab={tab}
                    onTab={setTab}
                    onClose={() => {
                        change("node", null);
                    }}
                />
            )}
        </>
    );
}

/** "5 nodes · 3 voting · 2 read-only", or "1 of 5 nodes shown · ..." under a filter. */
function described(nodes: readonly NodeInfo[], shown: readonly NodeInfo[]): string {
    const voting = nodes.filter((n) => n.voting).length;
    const total =
        shown.length === nodes.length
            ? `${count(nodes.length)} ${nodes.length === 1 ? "node" : "nodes"}`
            : `${count(shown.length)} of ${count(nodes.length)} nodes shown`;
    return `${total} · ${count(voting)} voting · ${count(nodes.length - voting)} read-only`;
}
