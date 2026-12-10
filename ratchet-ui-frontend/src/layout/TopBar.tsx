import { Bell, Lock, LockOpen } from "lucide-react";
import { Button, IconButton } from "../components/Button/Button";
import type { Session } from "../session/boot";
import { askUnlock, hasMethod, useLockState } from "../session/lock";
import { useLockSession } from "../session/useLockSession";
import styles from "./TopBar.module.css";
import { UserMenu } from "./UserMenu";

interface TopBarProps {
    session: Session;
    /** No cluster exists yet. */
    firstCluster: boolean;
}

/**
 * The bar above the page, under the banners: what waits for the user, the lock, and the user's
 * menu.
 */
export function TopBar({ session, firstCluster }: TopBarProps) {
    return (
        <header className={styles.topbar}>
            {/* What needs the user's attention (registrations, signed chains, rights): F7. */}
            <Button variant="ghost" small disabled title="Comes with F7">
                <Bell className={styles.icon} aria-hidden="true" />
                Pending
            </Button>
            <LockButton />
            <span className={styles.separator} aria-hidden="true" />
            <UserMenu session={session} firstCluster={firstCluster} />
        </header>
    );
}

/**
 * Locks the session while it is unlocked (an open lock), unlocks it while it is locked (a closed
 * one). Not there for a user with no way to unlock.
 */
function LockButton() {
    const { locked, methods } = useLockState();
    const { lock, locking } = useLockSession();

    if (!hasMethod(methods)) {
        return null;
    }

    if (locked) {
        return (
            <IconButton label="Unlock session" size="small" onClick={() => void askUnlock()}>
                <Lock aria-hidden="true" />
            </IconButton>
        );
    }

    return (
        <IconButton label="Lock session" size="small" disabled={locking} onClick={lock}>
            <LockOpen aria-hidden="true" />
        </IconButton>
    );
}
