import type { ReactNode } from "react";
import styles from "./KitPage.module.css";

/** One kit part in the sandbox: a small caps title over a framed box. */
export function Specimen({ title, children }: { title: string; children: ReactNode }) {
    return (
        <div className={styles.specimen}>
            <h2 className={styles.specimenTitle}>{title}</h2>
            <div className={styles.frame}>{children}</div>
        </div>
    );
}
