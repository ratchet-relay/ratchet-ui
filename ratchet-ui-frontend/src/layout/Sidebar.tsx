import { NavLink, useParams } from "react-router";
import type { Session } from "../session/boot";
import { ADMIN_ENTRIES, clusterEntries, COMMON_ENTRIES, type NavEntry } from "./navigation";
import styles from "./Sidebar.module.css";
import { UserMenu } from "./UserMenu";

interface SidebarProps {
    session: Session;
}

/**
 * The signed-in app's sidebar: the product and the cluster switcher, the navigation, the user menu.
 * Entries the user can never use are left out, not disabled.
 */
export function Sidebar({ session }: SidebarProps) {
    const { clusterId } = useParams();
    return (
        <aside className={styles.sidebar}>
            <div className={styles.head}>
                <p className={styles.product}>Ratchet UI</p>
                {/* The cluster switcher comes with F4. */}
                <p className={styles.switcher}>No cluster</p>
            </div>
            <nav className={styles.nav} aria-label="Main">
                {clusterId !== undefined && (
                    <Section title="Cluster" entries={clusterEntries(clusterId)} />
                )}
                <Section entries={COMMON_ENTRIES} />
                {session.admin && <Section title="Admin" entries={ADMIN_ENTRIES} />}
            </nav>
            <div className={styles.foot}>
                <UserMenu session={session} />
            </div>
        </aside>
    );
}

interface SectionProps {
    title?: string;
    entries: NavEntry[];
}

function Section({ title, entries }: SectionProps) {
    return (
        <div className={styles.section}>
            {title !== undefined && <h2 className={styles.sectionTitle}>{title}</h2>}
            <ul className={styles.list}>
                {entries.map((entry) => (
                    <li key={entry.to}>
                        <NavLink
                            to={entry.to}
                            end={entry.end ?? false}
                            className={({ isActive }) =>
                                [styles.link, isActive ? styles.current : ""].join(" ")
                            }
                        >
                            {entry.label}
                        </NavLink>
                    </li>
                ))}
            </ul>
        </div>
    );
}
