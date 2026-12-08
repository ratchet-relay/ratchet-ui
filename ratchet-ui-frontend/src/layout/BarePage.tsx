import { Outlet } from "react-router";
import { ProductMark } from "../components/ProductMark/ProductMark";
import styles from "./BarePage.module.css";

/** The frame of the pages outside the app: recovery, sign-in and limited sessions. */
export function BarePage() {
    return (
        <main className={styles.page}>
            <ProductMark place="bare" />
            <div className={styles.card}>
                <Outlet />
            </div>
        </main>
    );
}
