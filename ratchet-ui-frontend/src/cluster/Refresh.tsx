import type { UseQueryResult } from "@tanstack/react-query";
import { RefreshCw } from "lucide-react";
import { moment } from "../account/dates";
import { Button } from "../components/Button/Button";

interface RefreshProps {
    /** The page's reads that ran; a disabled one (no right) is left out, so nothing calls it. */
    queries: readonly UseQueryResult[];
}

/**
 * When the page was read, and Refresh: a cluster page reads when opened and when asked, never on
 * its own (every read is a call to the cluster with the user's certificate).
 */
export function Refresh({ queries }: RefreshProps) {
    const read = queries.map((q) => q.dataUpdatedAt).filter((at) => at > 0);
    const busy = queries.some((q) => q.isFetching);
    return (
        <>
            {read.length > 0 && (
                <span>Updated {moment(new Date(Math.min(...read)).toISOString())}</span>
            )}
            <Button
                small
                busy={busy}
                disabled={queries.length === 0}
                onClick={() => {
                    for (const q of queries) {
                        void q.refetch();
                    }
                }}
            >
                <RefreshCw aria-hidden="true" />
                Refresh
            </Button>
        </>
    );
}
