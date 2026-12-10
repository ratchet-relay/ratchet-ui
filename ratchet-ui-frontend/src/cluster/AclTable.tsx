import type { ReactNode } from "react";
import { Badge } from "../components/Badge/Badge";
import { Table, type Column } from "../components/Table/Table";
import styles from "./cluster.module.css";
import type { AclRule } from "./queries";

interface AclTableProps {
    title: string;
    description?: ReactNode;
    rules: readonly AclRule[];
    /** The quiet line when there are no rows. */
    empty: ReactNode;
}

/** ACL records, in the table's order: principal, topic pattern, and the actions as badges. */
export function AclTable({ title, description, rules, empty }: AclTableProps) {
    return (
        <Table
            title={title}
            description={description}
            columns={COLUMNS}
            rows={rules}
            rowKey={(r) => `${r.principal} ${r.topic}`}
            empty={empty}
        />
    );
}

const COLUMNS: Column<AclRule>[] = [
    {
        key: "principal",
        header: "Principal",
        sortValue: (r) => r.principal,
        cell: (r) => <span className={styles.mono}>{r.principal}</span>,
    },
    {
        key: "topic",
        header: "Topic pattern",
        sortValue: (r) => r.topic,
        cell: (r) => <span className={styles.mono}>{r.topic}</span>,
    },
    {
        key: "actions",
        header: "Actions",
        cell: (r) => (
            <span className={styles.inline}>
                {r.actions.map((a) => (
                    <Badge key={a}>{a}</Badge>
                ))}
            </span>
        ),
    },
];
