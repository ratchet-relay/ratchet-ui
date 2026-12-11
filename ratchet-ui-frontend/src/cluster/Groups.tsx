import { useState } from "react";
import { useSearchParams } from "react-router";
import { SelectField } from "../components/SelectField/SelectField";
import { TextField } from "../components/TextField/TextField";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { count } from "./format";
import { GroupPanel } from "./GroupPanel";
import { GroupsTable } from "./GroupsTable";
import { PageHead } from "./PageHead";
import { useGroups, useNodes, type Group, type NodeInfo } from "./queries";
import { Reading } from "./Reading";
import { Refresh } from "./Refresh";
import { mayRead, WITHHELD } from "./rights";

/** The state filter's value in the address (`?state=`) for degraded groups only. */
export const DEGRADED = "degraded";

const ABOUT = "A group is a set of nodes that stores its topics together.";

/**
 * The cluster's data groups (the canvas's Groups): the list, filtered by name and by state, and
 * under it the chosen group (`?group=<name>`) with its details, its nodes and its topics.
 */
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
                        description={ABOUT}
                        groups={[]}
                        nodes={[]}
                        empty={WITHHELD.groups}
                    />
                }
            >
                {(g) => <GroupList groups={g.groups} nodes={nodes.data?.nodes ?? []} />}
            </Reading>
        </div>
    );
}

interface GroupListProps {
    groups: readonly Group[];
    nodes: readonly NodeInfo[];
}

/** The list under its filters, and the chosen group's panel. */
function GroupList({ groups, nodes }: GroupListProps) {
    const [params, setParams] = useSearchParams();
    const [text, setText] = useState("");
    const [tab, setTab] = useState("details");
    const chosen = params.get("group");
    const state = params.get("state") === DEGRADED ? DEGRADED : "";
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
    const shown = groups.filter(
        (g) => g.name.toLowerCase().includes(needle) && (state === "" || g.degraded),
    );
    const toolbar = (
        <>
            <TextField
                label="Find"
                type="search"
                placeholder="Group name"
                value={text}
                onChange={(e) => {
                    setText(e.target.value);
                }}
            />
            <SelectField
                label="State"
                value={state}
                options={[
                    ["", "Any"],
                    [DEGRADED, "Degraded"],
                ]}
                onChange={(e) => {
                    change("state", e.target.value);
                }}
            />
        </>
    );
    const counted =
        shown.length === groups.length
            ? `${count(groups.length)} ${groups.length === 1 ? "group" : "groups"}.`
            : `${count(shown.length)} of ${count(groups.length)} groups shown.`;
    return (
        <>
            <GroupsTable
                description={`${counted} ${ABOUT}`}
                toolbar={toolbar}
                groups={shown}
                nodes={nodes}
                select={{
                    selected: chosen,
                    onSelect: (g) => {
                        change("group", g.name);
                    },
                    label: (g) => g.name,
                }}
                empty={
                    shown.length === groups.length
                        ? "The cluster listed no data groups."
                        : "No group matches the filters."
                }
            />
            {chosen !== null && (
                <GroupPanel
                    name={chosen}
                    group={groups.find((g) => g.name === chosen)}
                    nodes={nodes}
                    tab={tab}
                    onTab={setTab}
                    onClose={() => {
                        change("group", null);
                    }}
                />
            )}
        </>
    );
}
