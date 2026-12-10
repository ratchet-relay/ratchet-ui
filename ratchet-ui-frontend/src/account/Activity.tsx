import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { History } from "lucide-react";
import { api, read } from "../api/client";
import type { components } from "../api/schema.gen";
import type { AuditOutcome } from "../api/values";
import { Badge, type BadgeTone } from "../components/Badge/Badge";
import { EmptyState } from "../components/EmptyState/EmptyState";
import { ErrorState } from "../components/ErrorState/ErrorState";
import { SectionLoader } from "../components/Loader/Loader";
import { Table, type Column } from "../components/Table/Table";
import styles from "./account.module.css";
import { Card } from "../components/Card/Card";
import { moment } from "./dates";

type AuditEvent = components["schemas"]["AuditEventResponse"];

/** The query key of the user's own audit events, page by page. */
export const ACTIVITY_KEY = ["session", "audit"] as const;

const OUTCOMES: Record<AuditOutcome, { tone: BadgeTone; label: string }> = {
    ok: { tone: "success", label: "OK" },
    denied: { tone: "danger", label: "Denied" },
    failed: { tone: "danger", label: "Failed" },
    pending: { tone: "warning", label: "Pending" },
};

/**
 * The Your activity tab: the user's own audit events, newest first, a page at a time with Load
 * more. Clusters by name, from the user's cluster list; one no longer in it by its id.
 */
export function Activity() {
    const events = useInfiniteQuery({
        queryKey: ACTIVITY_KEY,
        queryFn: ({ pageParam }) =>
            read(
                api.GET("/api/session/audit", {
                    params: { query: pageParam === null ? {} : { before: String(pageParam) } },
                }),
            ),
        initialPageParam: null as number | null,
        getNextPageParam: (page) => page.next ?? undefined,
    });
    const clusters = useQuery({
        queryKey: ["clusters"],
        queryFn: () => read(api.GET("/api/clusters")),
    });

    // A failed Load more keeps the rows shown: only a first load without them shows its failure.
    if (events.data === undefined) {
        return (
            <Card title="Your activity">
                {events.isError ? (
                    <ErrorState
                        error={events.error}
                        size="section"
                        retrying={events.isFetching}
                        onRetry={() => void events.refetch()}
                    />
                ) : (
                    <SectionLoader label="Loading your activity" />
                )}
            </Card>
        );
    }

    const rows = events.data.pages.flatMap((page) => page.items);

    if (rows.length === 0) {
        return (
            <Card title="Your activity">
                <EmptyState
                    size="section"
                    icon={History}
                    title="Nothing yet"
                    text="What you do in Ratchet UI shows here."
                />
            </Card>
        );
    }

    const names = new Map((clusters.data ?? []).map((c) => [c.id, c.name]));
    const columns: readonly Column<AuditEvent>[] = [
        { key: "at", header: "Time", cell: (e) => moment(e.at) },
        {
            key: "action",
            header: "Action",
            cell: (e) => <code className={styles.code}>{e.action}</code>,
        },
        {
            key: "cluster",
            header: "Cluster",
            cell: (e) =>
                e.clusterId === null || e.clusterId === undefined
                    ? ""
                    : (names.get(e.clusterId) ?? `Cluster ${String(e.clusterId)}`),
        },
        { key: "target", header: "Target", cell: (e) => e.target ?? "" },
        { key: "outcome", header: "Outcome", cell: (e) => <Outcome outcome={e.outcome} /> },
    ];
    return (
        <Table
            title="Your activity"
            columns={columns}
            rows={rows}
            rowKey={(e) => String(e.id)}
            more={{
                hasMore: events.hasNextPage,
                loading: events.isFetchingNextPage,
                error: events.isFetchNextPageError ? events.error : null,
                onLoadMore: () => void events.fetchNextPage(),
            }}
        />
    );
}

function Outcome({ outcome }: { outcome: string }) {
    const known = OUTCOMES[outcome as AuditOutcome] as (typeof OUTCOMES)[AuditOutcome] | undefined;
    return known === undefined ? (
        <Badge>{outcome}</Badge>
    ) : (
        <Badge tone={known.tone}>{known.label}</Badge>
    );
}
