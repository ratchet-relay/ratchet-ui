import styles from "../layout/BarePage.module.css";

/** Shown while boot asks the backend where the app stands. */
export function Loading() {
    return (
        <main className={styles.page} aria-busy="true">
            <p>Loading…</p>
        </main>
    );
}
