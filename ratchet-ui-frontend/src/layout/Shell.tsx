import { Outlet } from "react-router";
import { useLocked } from "../session/locked";
import { useBoot } from "../session/useBoot";
import styles from "./Shell.module.css";
import { Sidebar } from "./Sidebar";

/** The signed-in app's frame: the sidebar, then the banners and the page. */
export function Shell() {
    const boot = useBoot();
    const locked = useLocked();

    if (boot.kind !== "signedIn") {
        return null;
    }

    return (
        <div className={styles.shell}>
            <Sidebar session={boot.session} />
            <main className={styles.main}>
                <div className={styles.banners}>
                    {boot.recoveryAccount && (
                        <p className={styles.notice} role="status">
                            Recovery is running. You are signed in as its account.
                        </p>
                    )}
                    {locked && (
                        <p className={styles.notice} role="status">
                            Your session is locked: cluster actions need it unlocked.
                        </p>
                    )}
                </div>
                <div className={styles.page}>
                    <Outlet />
                </div>
            </main>
        </div>
    );
}
