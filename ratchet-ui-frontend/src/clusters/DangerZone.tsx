import type { ReactNode } from "react";
import { useId } from "react";
import styles from "./clusters.module.css";

interface DangerZoneProps {
    /** What the action does, in bold: "Remove this cluster". */
    title: string;
    /** What it changes, and for whom. */
    text: ReactNode;
    /** The danger outline button that asks before doing it. */
    action: ReactNode;
}

/** The end of a page: one destructive action, said plainly, apart from the rest. */
export function DangerZone({ title, text, action }: DangerZoneProps) {
    const id = useId();
    return (
        <section className={styles.dangerZone} aria-labelledby={id}>
            <h2 className={styles.dangerTitle} id={id}>
                Danger zone
            </h2>
            <div className={styles.dangerRow}>
                <div className={styles.lines}>
                    <strong>{title}</strong>
                    <span className={styles.muted}>{text}</span>
                </div>
                {action}
            </div>
        </section>
    );
}
