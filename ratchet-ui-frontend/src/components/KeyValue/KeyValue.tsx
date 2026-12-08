import type { ReactNode } from "react";
import styles from "./KeyValue.module.css";

interface KeyValueProps {
    /** Each row: its label and its value. */
    rows: readonly (readonly [string, ReactNode])[];
}

/** Labels and their values in two columns. */
export function KeyValue({ rows }: KeyValueProps) {
    return (
        <dl className={styles.list}>
            {rows.map(([label, value]) => (
                <div key={label} className={styles.row}>
                    <dt>{label}</dt>
                    <dd>{value}</dd>
                </div>
            ))}
        </dl>
    );
}
