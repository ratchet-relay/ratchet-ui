import { ChevronRight } from "lucide-react";
import { matchPath, NavLink, useLocation } from "react-router";
import { ProductMark } from "../components/ProductMark/ProductMark";
import type { Session } from "../session/boot";
import { ClusterSwitcher } from "./ClusterSwitcher";
import {
    ADMIN_SECTION,
    clusterSection,
    isGroup,
    type NavEntry,
    type NavGroup,
    type NavSection,
    UI_SECTION,
} from "./navigation";
import { useSelectedCluster } from "./selectedCluster";
import styles from "./Sidebar.module.css";
import { YourAccess } from "./YourAccess";

interface SidebarProps {
    session: Session;
    /** No cluster exists yet. */
    firstCluster: boolean;
}

/**
 * The signed-in app's sidebar: the product, the cluster switcher, the navigation (Clusters first,
 * untitled; then, once a cluster is chosen, its pages; then Admin) and the user's access in the
 * chosen cluster. Account is in the user menu, not here. The chosen cluster stays chosen on the
 * pages outside it (Clusters, Account, Admin). Entries the user can never use are left out, not
 * disabled.
 */
export function Sidebar({ session, firstCluster }: SidebarProps) {
    const selected = useSelectedCluster(session.id);
    return (
        <aside className={styles.sidebar}>
            <ProductMark place="shell" />
            <ClusterSwitcher
                firstCluster={firstCluster}
                canAddCluster={session.canAddCluster}
                selected={selected}
            />
            <nav className={styles.nav} aria-label="Main">
                <Section section={UI_SECTION} />
                {selected !== null && <Section section={clusterSection(String(selected))} />}
                {session.admin && <Section section={ADMIN_SECTION} />}
            </nav>
            {selected !== null && <YourAccess clusterId={selected} />}
        </aside>
    );
}

function Section({ section }: { section: NavSection }) {
    return (
        <div>
            {section.title !== undefined && <h2 className={styles.title}>{section.title}</h2>}
            <ul className={styles.list}>
                {section.items.map((item) => (
                    <li key={item.label}>
                        {isGroup(item) ? <Group group={item} /> : <Entry entry={item} />}
                    </li>
                ))}
            </ul>
        </div>
    );
}

/** A heading that opens and closes its links; open from the start, marked when one is current. */
function Group({ group }: { group: NavGroup }) {
    const { pathname } = useLocation();
    const current = group.entries.some(
        (e) => matchPath({ path: e.to, end: e.end ?? false }, pathname) !== null,
    );
    return (
        <details className={styles.group} open>
            <summary className={`${styles.link} ${current ? styles.groupCurrent : ""}`}>
                {group.label}
                <ChevronRight className={styles.chevron} aria-hidden="true" />
            </summary>
            <ul className={styles.sub}>
                {group.entries.map((entry) => (
                    <li key={entry.to}>
                        <Entry entry={entry} />
                    </li>
                ))}
            </ul>
        </details>
    );
}

function Entry({ entry }: { entry: NavEntry }) {
    return (
        <NavLink
            to={entry.to}
            end={entry.end ?? false}
            className={({ isActive }) => `${styles.link} ${isActive ? styles.current : ""}`}
        >
            {entry.label}
        </NavLink>
    );
}
