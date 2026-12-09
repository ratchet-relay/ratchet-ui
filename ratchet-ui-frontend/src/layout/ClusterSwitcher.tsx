import { ChevronDown, Server } from "lucide-react";
import { DropdownMenu } from "radix-ui";
import { useNavigate } from "react-router";
import menu from "../components/Menu/Menu.module.css";
import styles from "./ClusterSwitcher.module.css";

interface ClusterSwitcherProps {
    /** No cluster exists yet: nothing to switch to. */
    firstCluster: boolean;
    canAddCluster: boolean;
}

/**
 * The cluster switcher at the top of the sidebar. With no cluster yet it only says so. The list of
 * the user's clusters, with their state, comes with F4; until then the menu opens the Clusters page
 * and, for those who may, Add cluster.
 */
export function ClusterSwitcher({ firstCluster, canAddCluster }: ClusterSwitcherProps) {
    const navigate = useNavigate();

    if (firstCluster) {
        return (
            <div className={styles.switcher}>
                <Face name="No clusters yet" meta="Nothing to switch to" />
            </div>
        );
    }

    return (
        <DropdownMenu.Root>
            <DropdownMenu.Trigger className={`${styles.switcher} ${styles.button}`}>
                <Face name="Choose a cluster" meta="The list comes with F4" />
                <ChevronDown className={styles.chevron} aria-hidden="true" />
            </DropdownMenu.Trigger>
            <DropdownMenu.Portal>
                <DropdownMenu.Content
                    className={`${menu.content} ${menu.full}`}
                    align="start"
                    sideOffset={4}
                >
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
                            Add cluster
                        </DropdownMenu.Item>
                    )}
                </DropdownMenu.Content>
            </DropdownMenu.Portal>
        </DropdownMenu.Root>
    );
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
