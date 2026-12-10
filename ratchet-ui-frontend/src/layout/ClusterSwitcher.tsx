import { ChevronDown, Server } from "lucide-react";
import { DropdownMenu } from "radix-ui";
import { useNavigate } from "react-router";
import { day } from "../account/dates";
import { useClusters, type ClusterItem } from "../clusters/queries";
import { accessOf, mine } from "../clusters/status";
import menu from "../components/Menu/Menu.module.css";
import styles from "./ClusterSwitcher.module.css";

interface ClusterSwitcherProps {
    /** No cluster exists yet: nothing to switch to. */
    firstCluster: boolean;
    canAddCluster: boolean;
    /** The chosen cluster (`useSelectedCluster`), or null. */
    selected: number | null;
}

/**
 * The cluster switcher at the top of the sidebar: the cluster being worked in, and a menu of the
 * user's own clusters (those they have a certificate for, expired ones marked), then All clusters
 * and, for those who may, Connect to a new cluster. No health: it would need each cluster called with the
 * user's certificate (`f1.md` section 16, point 1).
 */
export function ClusterSwitcher({ firstCluster, canAddCluster, selected }: ClusterSwitcherProps) {
    if (firstCluster) {
        return (
            <div className={styles.switcher}>
                <Face name="No clusters yet" meta="Nothing to switch to" />
            </div>
        );
    }

    return <Switcher canAddCluster={canAddCluster} selected={selected} />;
}

function Switcher({
    canAddCluster,
    selected,
}: {
    canAddCluster: boolean;
    selected: number | null;
}) {
    const navigate = useNavigate();
    const clusters = useClusters();
    const own = mine(clusters.data ?? []).sort((a, b) => a.name.localeCompare(b.name));
    const here = own.find((c) => c.id === selected) ?? null;
    return (
        <DropdownMenu.Root>
            <DropdownMenu.Trigger className={`${styles.switcher} ${styles.button}`}>
                {here === null ? (
                    <Face name="Choose a cluster" meta={count(own.length)} />
                ) : (
                    <Face name={here.name} meta={accessLine(here)} />
                )}
                <ChevronDown className={styles.chevron} aria-hidden="true" />
            </DropdownMenu.Trigger>
            <DropdownMenu.Portal>
                <DropdownMenu.Content
                    className={`${menu.content} ${menu.full}`}
                    align="start"
                    sideOffset={4}
                >
                    <DropdownMenu.Label className={menu.label}>Your clusters</DropdownMenu.Label>
                    {own.length === 0 && (
                        <DropdownMenu.Item className={menu.item} disabled>
                            None connected yet
                        </DropdownMenu.Item>
                    )}
                    {own.map((c) => (
                        <DropdownMenu.Item
                            key={c.id}
                            className={menu.item}
                            onSelect={() => {
                                void navigate(`/c/${String(c.id)}`);
                            }}
                        >
                            <span>
                                {c.name}
                                <span
                                    className={`${menu.note} ${expired(c) ? styles.expired : ""}`}
                                >
                                    {accessLine(c)}
                                </span>
                            </span>
                        </DropdownMenu.Item>
                    ))}
                    <DropdownMenu.Separator className={menu.separator} />
                    <DropdownMenu.Item
                        className={menu.item}
                        onSelect={() => {
                            void navigate("/clusters");
                        }}
                    >
                        All clusters
                    </DropdownMenu.Item>
                    {canAddCluster && (
                        <DropdownMenu.Item
                            className={menu.item}
                            onSelect={() => {
                                void navigate("/clusters/add");
                            }}
                        >
                            Connect to a new cluster
                        </DropdownMenu.Item>
                    )}
                </DropdownMenu.Content>
            </DropdownMenu.Portal>
        </DropdownMenu.Root>
    );
}

function count(n: number): string {
    if (n === 0) {
        return "None connected yet";
    }

    return n === 1 ? "1 of your clusters" : `${String(n)} of your clusters`;
}

function expired(cluster: ClusterItem): boolean {
    return accessOf(cluster).kind === "expired";
}

/** The user's access line for one of their clusters: its certificate's date, or Expired. */
function accessLine(cluster: ClusterItem): string {
    const access = accessOf(cluster);

    switch (access.kind) {
        case "connected":
            return `Valid until ${day(access.notAfter)}`;
        case "expired":
            return `Expired ${day(access.notAfter)}`;
        case "notConnected":
            return "Not connected";
        case "pending":
            return "Being set up";
    }
}

function Face({ name, meta }: { name: string; meta: string }) {
    return (
        <>
            <span className={styles.icon}>
                <Server aria-hidden="true" />
            </span>
            <span className={styles.text}>
                <span className={styles.name}>{name}</span>
                <span className={styles.meta}>{meta}</span>
            </span>
        </>
    );
}
