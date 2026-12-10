/** One link of the sidebar: its label and the address it opens. */
export interface NavEntry {
    label: string;
    to: string;
    /** Marked current only on its own address, not below it. */
    end?: boolean;
}

/** Links under a heading that opens and closes, such as Infrastructure. */
export interface NavGroup {
    label: string;
    entries: NavEntry[];
}

export type NavItem = NavEntry | NavGroup;

/** A part of the sidebar, under its title when it has one. */
export interface NavSection {
    title?: string;
    items: NavItem[];
}

export function isGroup(item: NavItem): item is NavGroup {
    return "entries" in item;
}

/** The cluster section, for the cluster the address names. */
export function clusterSection(clusterId: string): NavSection {
    const base = `/c/${encodeURIComponent(clusterId)}`;
    return {
        title: "Cluster management",
        items: [
            { label: "Overview", to: base, end: true },
            { label: "Topics", to: `${base}/topics` },
            { label: "ACLs", to: `${base}/acls` },
            { label: "Transactions", to: `${base}/transactions` },
            {
                label: "Infrastructure",
                entries: [
                    { label: "Nodes", to: `${base}/nodes` },
                    { label: "Groups", to: `${base}/groups` },
                    { label: "Cluster settings", to: `${base}/settings` },
                ],
            },
        ],
    };
}

/**
 * The links every signed-in user sees, first and without a title: the cluster directory and their
 * own account.
 */
export const UI_SECTION: NavSection = {
    items: [
        { label: "Clusters", to: "/clusters" },
        { label: "Account", to: "/account" },
    ],
};

/** The Admin section, for UI admins only. */
export const ADMIN_SECTION: NavSection = {
    title: "Admin",
    items: [
        {
            label: "People",
            entries: [
                { label: "Users", to: "/admin/users" },
                { label: "Registrations", to: "/admin/registrations" },
            ],
        },
        {
            label: "Sign-in",
            entries: [
                { label: "Login methods", to: "/admin/login-methods" },
                { label: "Domains", to: "/admin/domains" },
            ],
        },
        {
            label: "System",
            entries: [
                { label: "Audit log", to: "/admin/audit" },
                { label: "Email", to: "/admin/smtp" },
                { label: "UI settings", to: "/admin/settings" },
            ],
        },
    ],
};
