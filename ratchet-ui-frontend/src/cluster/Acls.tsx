import { useState } from "react";
import { Badge } from "../components/Badge/Badge";
import { TextField } from "../components/TextField/TextField";
import { AclTable } from "./AclTable";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { count } from "./format";
import { PageHead } from "./PageHead";
import { useAcls, type AclTable as Rules } from "./queries";
import { Reading } from "./Reading";
import { Refresh } from "./Refresh";
import { NO_ACLS, viewOf } from "./rights";

const TITLE = "Records";

const PATTERNS =
    "Topic patterns are prefixes: orders.* covers every topic that starts with orders.";

/**
 * The ACL records the user may see (the canvas's ACLs, changes left for F6): the table's version,
 * which records the user's rights show, and two filters in the browser, by principal and by topic
 * pattern. Every certificate may read its part of the table.
 */
export function Acls() {
    const { cluster } = useClusterView();
    const acls = useAcls(cluster.id);
    return (
        <div className={styles.page}>
            <PageHead title="ACLs" actions={<Refresh queries={[acls]} />} />
            <Reading
                query={acls}
                allowed
                loading="Loading ACL records"
                withheld={<AclTable title={TITLE} rules={[]} empty={NO_ACLS} />}
            >
                {(table) => <Filtered table={table} />}
            </Reading>
        </div>
    );
}

/** The records under the two filters, with the view and the table's version above them. */
function Filtered({ table }: { table: Rules }) {
    const [principal, setPrincipal] = useState("");
    const [topic, setTopic] = useState("");
    const byPrincipal = principal.trim().toLowerCase();
    const byTopic = topic.trim().toLowerCase();
    const shown = table.rules.filter(
        (r) =>
            r.principal.toLowerCase().includes(byPrincipal) &&
            r.topic.toLowerCase().includes(byTopic),
    );
    const filtered = shown.length !== table.rules.length;
    const counted = filtered
        ? `${count(shown.length)} of ${count(table.rules.length)} records.`
        : `${count(table.rules.length)} ${table.rules.length === 1 ? "record" : "records"}.`;
    const view = viewOf(table.view);
    return (
        <>
            <div className={styles.health}>
                <Badge tone="info">View: {view.name}</Badge>
                <span className={styles.muted}>
                    {view.about} Table version {String(table.version)}.
                </span>
            </div>
            <div className={styles.filters}>
                <TextField
                    label="Principal"
                    type="search"
                    placeholder="spiffe://"
                    value={principal}
                    onChange={(e) => {
                        setPrincipal(e.target.value);
                    }}
                />
                <TextField
                    label="Topic"
                    type="search"
                    placeholder="Topic pattern"
                    value={topic}
                    onChange={(e) => {
                        setTopic(e.target.value);
                    }}
                />
            </div>
            <AclTable
                title={TITLE}
                description={`${counted} ${PATTERNS}`}
                rules={shown}
                empty={filtered ? "No record matches the filters." : "You see no records here."}
            />
        </>
    );
}
