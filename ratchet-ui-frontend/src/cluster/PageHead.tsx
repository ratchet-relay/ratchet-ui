import type { ReactNode } from "react";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";

interface PageHeadProps {
    title: string;
    /** At the right, such as when the page was read and Refresh. */
    actions?: ReactNode;
}

/** A cluster page's head: the cluster's name above the page's title. */
export function PageHead({ title, actions }: PageHeadProps) {
    const { cluster } = useClusterView();
    return (
        <div className={styles.head}>
            <div className={styles.heading}>
                <p className={styles.crumbs}>{cluster.name}</p>
                <h1 className={styles.title}>{title}</h1>
            </div>
            {actions !== undefined && <div className={styles.headActions}>{actions}</div>}
        </div>
    );
}
