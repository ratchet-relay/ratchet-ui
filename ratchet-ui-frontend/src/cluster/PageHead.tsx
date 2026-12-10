import type { ReactNode } from "react";
import { Link } from "react-router";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";

interface PageHeadProps {
    title: string;
    /** At the right, such as when the page was read and Refresh. */
    actions?: ReactNode;
    /** The page this one is part of, after the cluster's name: Topics, above one topic. */
    parent?: { label: string; to: string };
}

/** A cluster page's head: the cluster's name (and the parent page) above the page's title. */
export function PageHead({ title, actions, parent }: PageHeadProps) {
    const { cluster } = useClusterView();
    return (
        <div className={styles.head}>
            <div className={styles.heading}>
                <p className={styles.crumbs}>
                    {cluster.name}
                    {parent !== undefined && (
                        <>
                            {" / "}
                            <Link to={parent.to}>{parent.label}</Link>
                        </>
                    )}
                </p>
                <h1 className={styles.title}>{title}</h1>
            </div>
            {actions !== undefined && <div className={styles.headActions}>{actions}</div>}
        </div>
    );
}
