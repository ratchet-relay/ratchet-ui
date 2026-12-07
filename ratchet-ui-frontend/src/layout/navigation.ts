/** One entry of the sidebar: its label and the address it opens. */
export interface NavEntry {
    label: string;
    to: string;
    /** Marked current only on its own address, not below it. */
    end?: boolean;
}

/** The cluster section's entries, for the cluster the address names. */
export function clusterEntries(clusterId: string): NavEntry[] {
    const base = `/c/${encodeURIComponent(clusterId)}`;
    return [
        { label: "Overview", to: base, end: true },
        { label: "Nodes", to: `${base}/nodes` },
        { label: "Groups", to: `${base}/groups` },
        { label: "Topics", to: `${base}/topics` },
        { label: "ACLs", to: `${base}/acls` },
        { label: "Settings", to: `${base}/settings` },
        { label: "Transactions", to: `${base}/transactions` },
    ];
}

/** The entries every signed-in user sees. */
export const COMMON_ENTRIES: NavEntry[] = [
    { label: "Clusters", to: "/clusters" },
    { label: "Account", to: "/account" },
];

/** The Admin section's entries, for UI admins only. */
export const ADMIN_ENTRIES: NavEntry[] = [
    { label: "Users", to: "/admin/users" },
    { label: "Registrations", to: "/admin/registrations" },
    { label: "Login methods", to: "/admin/login-methods" },
    { label: "Domains", to: "/admin/domains" },
    { label: "Settings", to: "/admin/settings" },
    { label: "SMTP", to: "/admin/smtp" },
    { label: "Audit", to: "/admin/audit" },
];
