import { Bell } from "lucide-react";
import { Button } from "../components/Button/Button";
import type { Session } from "../session/boot";
import styles from "./TopBar.module.css";
import { UserMenu } from "./UserMenu";

interface TopBarProps {
    session: Session;
    /** No cluster exists yet. */
    firstCluster: boolean;
}

/** The bar above the page, under the banners: what waits for the user, and the user's menu. */
export function TopBar({ session, firstCluster }: TopBarProps) {
    return (
        <header className={styles.topbar}>
            {/* What needs the user's attention (registrations, signed chains, rights): F7. */}
            <Button variant="ghost" small disabled title="Comes with F7">
                <Bell className={styles.icon} aria-hidden="true" />
                Pending
            </Button>
            <span className={styles.separator} aria-hidden="true" />
            <UserMenu session={session} firstCluster={firstCluster} />
        </header>
    );
}
