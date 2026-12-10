import type { UseQueryResult } from "@tanstack/react-query";
import { useEffect, type ReactNode } from "react";
import { ApiProblem } from "../api/problem";
import { ErrorState } from "../components/ErrorState/ErrorState";
import { SectionLoader } from "../components/Loader/Loader";
import { useClusterView } from "./ClusterFrame";
import { useRightsChanged } from "./queries";

interface ReadingProps<T> {
    /** The read; disabled when {@link allowed} is false, so nothing was called. */
    query: UseQueryResult<T>;
    /** Whether the user's rights let them read it (`rights.ts`, `mayRead`). */
    allowed: boolean;
    /**
     * What shows when they may not, or the cluster said no (`denied`): not an error, usually the
     * section's table, empty, with one quiet line why (`f1.md` section 17).
     */
    withheld: ReactNode;
    /** The loader's label, such as "Loading nodes". */
    loading: string;
    children: (data: T) => ReactNode;
}

/**
 * One section of a cluster page read from the cluster: its loader, its error with Try again, or,
 * when the certificate may not read it, the quiet {@link ReadingProps.withheld} in its place. A
 * denial that changed the user's rights (`rightsChanged`) reads the rights again.
 */
export function Reading<T>({ query, allowed, withheld, loading, children }: ReadingProps<T>) {
    const { cluster } = useClusterView();
    const rightsChanged = useRightsChanged(cluster.id);
    const denied =
        query.error instanceof ApiProblem && query.error.is("denied") ? query.error : null;
    const changed = denied?.body.rightsChanged === true;

    useEffect(() => {
        if (changed) {
            void rightsChanged();
        }
    }, [changed, rightsChanged]);

    if (!allowed || denied !== null) {
        return withheld;
    }

    if (query.isError) {
        return (
            <ErrorState
                error={query.error}
                onRetry={() => void query.refetch()}
                retrying={query.isFetching}
            />
        );
    }

    if (query.isPending) {
        return <SectionLoader label={loading} />;
    }

    return children(query.data);
}
