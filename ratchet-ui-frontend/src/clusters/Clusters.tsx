import { Plus, Server } from "lucide-react";
import type { ReactNode } from "react";
import { Navigate } from "react-router";
import { day } from "../account/dates";
import { Badge } from "../components/Badge/Badge";
import { ButtonLink } from "../components/Button/Button";
import { EmptyState } from "../components/EmptyState/EmptyState";
import { ErrorState } from "../components/ErrorState/ErrorState";
import { PageLoader, SectionLoader } from "../components/Loader/Loader";
import { MenuLink, RowMenu } from "../components/Menu/Menu";
import { Notice } from "../components/Notice/Notice";
import { Table, type Column } from "../components/Table/Table";
import { storedCluster } from "../layout/selectedCluster";
import { useBoot } from "../session/useBoot";
import styles from "./clusters.module.css";
import { useClusters, type ClusterItem } from "./queries";
import { accessOf, isIssued, mine, modeName } from "./status";

/**
 * The signed-in app's first page: the overview of the cluster the user last opened while it is
 * usable, else of their first usable cluster by name, else the Clusters page.
 */
export function Home() {
    const boot = useBoot();

    if (boot.kind === "signedIn" && boot.firstCluster) {
        return <Navigate to="/clusters" replace />;
    }

    return <FirstUsable userId={boot.kind === "signedIn" ? boot.session.id : null} />;
}

/** The overview of the cluster the user last opened, if still usable, else the first by name. */
function FirstUsable({ userId }: { userId: number | null }) {
    const clusters = useClusters();

    if (clusters.isPending) {
        return <PageLoader />;
    }

    const usable = mine(clusters.data ?? [])
        .filter((c) => accessOf(c).kind === "connected")
        .sort((a, b) => a.name.localeCompare(b.name));
    const last = userId === null ? null : storedCluster(userId);
    const first = usable.find((c) => c.id === last) ?? usable[0];
    return <Navigate to={first === undefined ? "/clusters" : `/c/${String(first.id)}`} replace />;
}

/**
 * The Clusters page: the directory of every cluster in this UI, read from what the UI stores, with
 * where the user stands in each (`f1.md` section 16, points 1 to 3). While no cluster exists it
 * says what comes next: the first account adds one, everyone else waits.
 */
export function Clusters() {
    const boot = useBoot();

    if (boot.kind !== "signedIn") {
        return null;
    }

    const canAdd = boot.session.canAddCluster;
    const add = canAdd ? (
        <ButtonLink to="/clusters/add" variant="primary">
            <Plus aria-hidden="true" />
            Connect to a new cluster
        </ButtonLink>
    ) : undefined;
    return (
        <div className={styles.page}>
            <h1 className={styles.title}>Clusters</h1>
            {boot.firstCluster ? (
                <FirstCluster canAdd={canAdd} add={add} />
            ) : (
                <Directory add={add} />
            )}
        </div>
    );
}

interface FirstClusterProps {
    canAdd: boolean;
    add: ReactNode;
}

/** No cluster yet: the first account adds it; others wait for them. */
function FirstCluster({ canAdd, add }: FirstClusterProps) {
    return canAdd ? (
        <EmptyState
            size="page"
            icon={Server}
            title="Connect to your first cluster"
            text="A certificate with admin on * there makes you an admin of Ratchet UI."
            action={add}
        />
    ) : (
        <EmptyState
            size="page"
            icon={Server}
            title="No clusters yet"
            text="The person who set up Ratchet UI connects the first one. Until then there is nothing to do here."
        />
    );
}

/** Every cluster the user may see, as a table, with Connect to a new cluster for those who may. */
function Directory({ add }: { add: ReactNode }) {
    const clusters = useClusters();

    if (clusters.isPending) {
        return <SectionLoader label="Loading clusters" />;
    }

    if (clusters.isError) {
        return (
            <ErrorState
                error={clusters.error}
                onRetry={() => void clusters.refetch()}
                retrying={clusters.isFetching}
            />
        );
    }

    const rows = clusters.data;

    if (rows.length === 0) {
        return (
            <EmptyState
                size="page"
                icon={Server}
                title="No clusters"
                text="None are in this UI now. A UI admin adds them."
                action={add}
            />
        );
    }

    return (
        <>
            {mine(rows).length === 0 && (
                <Notice tone="info" title="Add your certificate for a cluster to start">
                    Upload your certificate for one, or enroll on a cluster where the UI issues
                    certificates. Until then you see only this directory.
                </Notice>
            )}
            <Table
                title="All clusters"
                description="Read from what the UI stores, with your certificate's dates: no cluster is contacted."
                actions={add}
                columns={COLUMNS}
                rows={rows}
                rowKey={(c) => String(c.id)}
                rowMenu={(c) => <ClusterMenu cluster={c} />}
                sort={{ column: "name", direction: "ascending" }}
            />
        </>
    );
}

const COLUMNS: readonly Column<ClusterItem>[] = [
    {
        key: "name",
        header: "Name",
        sortValue: (c) => c.name,
        cell: (c) => (
            <span className={styles.nameCell}>
                <span className={styles.name}>{c.name}</span>
                {c.state === "pending" && <Badge tone="warning">Pending</Badge>}
            </span>
        ),
    },
    {
        key: "mode",
        header: "Mode",
        sortValue: (c) => modeName(c.mode),
        cell: (c) => <Badge tone={isIssued(c.mode) ? "info" : "neutral"}>{modeName(c.mode)}</Badge>,
    },
    {
        key: "trustDomain",
        header: "Trust domain",
        sortValue: (c) => c.trustDomain,
        cell: (c) => <code className={styles.mono}>{c.trustDomain}</code>,
    },
    {
        key: "added",
        header: "Added",
        sortValue: (c) => c.addedAt,
        cell: (c) => (
            <span className={styles.lines}>
                {c.addedBy !== null && c.addedBy !== undefined && <span>{c.addedBy}</span>}
                <span className={styles.muted}>{day(c.addedAt)}</span>
            </span>
        ),
    },
    { key: "status", header: "Your status", cell: (c) => <YourStatus cluster={c} /> },
];

/**
 * Where a cluster's row leads: its overview while the user's certificate there is usable, the
 * cluster's own page (About, with Edit for its admins), and their certificate for it, named by
 * what there is to do.
 */
function ClusterMenu({ cluster }: { cluster: ClusterItem }) {
    const page = `/clusters/${String(cluster.id)}`;
    const certificate = certificateItem(cluster);
    return (
        <RowMenu name={cluster.name}>
            {accessOf(cluster).kind === "connected" && (
                <MenuLink to={`/c/${String(cluster.id)}`}>Open overview</MenuLink>
            )}
            <MenuLink to={page}>Cluster details</MenuLink>
            {certificate !== null && <MenuLink to={`${page}/certificate`}>{certificate}</MenuLink>}
        </RowMenu>
    );
}

/**
 * The certificate item's name: what the user has, or what to do to get one; none while the cluster
 * is being set up.
 */
function certificateItem(cluster: ClusterItem): string | null {
    switch (accessOf(cluster).kind) {
        case "connected":
            return "Your certificate";
        case "pending":
            return null;
        case "expired":
            return "Replace your certificate";
        case "notConnected":
            return isIssued(cluster.mode) ? "Enroll" : "Add your certificate";
    }
}

/** Where the user stands with a cluster, and the one thing to do about it. */
function YourStatus({ cluster }: { cluster: ClusterItem }) {
    const access = accessOf(cluster);
    const page = `/clusters/${String(cluster.id)}`;
    const certificate = `${page}/certificate`;

    switch (access.kind) {
        case "connected":
            return (
                <span className={styles.lines}>
                    <span>Connected</span>
                    <span className={styles.muted}>Valid until {day(access.notAfter)}</span>
                </span>
            );
        case "expired":
            return (
                <span className={styles.status}>
                    <span className={styles.danger}>Expired {day(access.notAfter)}</span>
                    <ButtonLink
                        to={certificate}
                        small
                        aria-label={`Replace your certificate for ${cluster.name}`}
                    >
                        Replace
                    </ButtonLink>
                </span>
            );
        case "notConnected": {
            const issued = isIssued(cluster.mode);
            const verb = issued ? "Enroll" : "Add your certificate";
            return (
                <span className={styles.status}>
                    <span className={styles.muted}>Not connected</span>
                    <ButtonLink
                        to={certificate}
                        small
                        aria-label={
                            issued
                                ? `Enroll on ${cluster.name}`
                                : `Add your certificate for ${cluster.name}`
                        }
                    >
                        {verb}
                    </ButtonLink>
                </span>
            );
        }
        case "pending": {
            const by = cluster.addedBy ?? null;
            return (
                <span className={styles.muted}>
                    {by === null ? "Being set up" : `Being set up by ${by}`}
                </span>
            );
        }
    }
}
