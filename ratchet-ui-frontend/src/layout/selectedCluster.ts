import { useEffect } from "react";
import { useParams } from "react-router";
import { useClusters } from "../clusters/queries";
import { mine } from "../clusters/status";

/**
 * Where the cluster a user last opened is kept, per browser and per user (another user signing in
 * on the same browser does not inherit it).
 */
export function selectedClusterKey(userId: number): string {
    return `ratchet-ui.cluster.${String(userId)}`;
}

/** The cluster the user last opened, or null when none is kept or storage cannot be read. */
export function storedCluster(userId: number): number | null {
    try {
        const value = Number(window.localStorage.getItem(selectedClusterKey(userId)));
        return Number.isSafeInteger(value) && value > 0 ? value : null;
    } catch {
        return null;
    }
}

function store(userId: number, clusterId: number | null): void {
    try {
        if (clusterId === null) {
            window.localStorage.removeItem(selectedClusterKey(userId));
        } else {
            window.localStorage.setItem(selectedClusterKey(userId), String(clusterId));
        }
    } catch {
        // Storage is off: the choice lasts while the user stays inside the cluster's pages.
    }
}

/**
 * The cluster the sidebar and the switcher stand on: the one in the address inside `/c/:id`, else
 * the one the user last opened, while it is still one of theirs (they hold a certificate for it).
 * Opening one of theirs remembers it; one that left their list is forgotten. Null while the list
 * loads, and when nothing was chosen yet.
 */
export function useSelectedCluster(userId: number): number | null {
    const param = Number(useParams().clusterId);
    const fromAddress = Number.isSafeInteger(param) ? param : null;
    const clusters = useClusters();
    const own = clusters.isSuccess ? mine(clusters.data).map((c) => c.id) : null;
    const stored = storedCluster(userId);
    const remember = fromAddress !== null && own?.includes(fromAddress) === true;
    const forget = fromAddress === null && stored !== null && own?.includes(stored) === false;

    useEffect(() => {
        if (remember) {
            store(userId, fromAddress);
        } else if (forget) {
            store(userId, null);
        }
    }, [userId, fromAddress, remember, forget]);

    if (fromAddress !== null) {
        return fromAddress;
    }

    return stored !== null && own?.includes(stored) === true ? stored : null;
}
