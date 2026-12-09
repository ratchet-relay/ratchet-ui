import { Plus, Server } from "lucide-react";
import { Navigate } from "react-router";
import { ButtonLink } from "../components/Button/Button";
import { useBoot } from "../session/useBoot";
import styles from "./Clusters.module.css";
import { Placeholder } from "./Placeholder";

/** The signed-in app's first page: the Clusters page while no cluster exists, else F4 and F5's. */
export function Home() {
    const boot = useBoot();

    if (boot.kind === "signedIn" && boot.firstCluster) {
        return <Navigate to="/clusters" replace />;
    }

    return <Placeholder title="Ratchet UI" slice="F4 and F5" />;
}

/**
 * The Clusters page. While no cluster exists it says what comes next: the first account adds one,
 * everyone else waits. The list itself comes with F4.
 */
export function Clusters() {
    const boot = useBoot();

    if (boot.kind !== "signedIn" || !boot.firstCluster) {
        return <Placeholder title="Clusters" slice="F4" />;
    }

    const first = boot.session.canAddCluster;
    return (
        <>
            <h1 className={styles.title}>Clusters</h1>
            <div className={styles.empty}>
                <Server className={styles.icon} aria-hidden="true" />
                <h2 className={styles.heading}>
                    {first ? "Add your first cluster" : "No clusters yet"}
                </h2>
                <p className={styles.text}>
                    {first
                        ? "A certificate with admin on * there makes you an admin of Ratchet UI."
                        : "The person who set up Ratchet UI adds the first one. Until then there is nothing to do here."}
                </p>
                {first && (
                    <ButtonLink to="/clusters/add" variant="primary">
                        <Plus className={styles.buttonIcon} aria-hidden="true" />
                        Add cluster
                    </ButtonLink>
                )}
            </div>
        </>
    );
}
