import { Outlet } from "react-router";
import styles from "./BarePage.module.css";

/** The frame of the pages outside the app: setup, recovery, sign-in and limited sessions. */
export function BarePage() {
    return (
        <main className={styles.page}>
            <div className={styles.card}>
                <p className={styles.product}>Ratchet UI</p>
                <Outlet />
            </div>
        </main>
    );
}
