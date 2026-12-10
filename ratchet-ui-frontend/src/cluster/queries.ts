import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useCallback, useState } from "react";
import { api, read } from "../api/client";
import type { components } from "../api/schema.gen";

/** The user's rights on a cluster, as read from it with their certificate. */
export type Me = components["schemas"]["MeResponse"];

/** The cluster's health: the worst node's state, and every node. */
export type ClusterHealth = components["schemas"]["ClusterHealthResponse"];

/** One node, as the cluster lists it. */
export type NodeInfo = components["schemas"]["NodeResponse"];

/** One node's own health: its state and why it is not OK. */
export type NodeHealth = components["schemas"]["NodeHealthResponse"];

/** One data group. */
export type Group = components["schemas"]["GroupResponse"];

/** The cluster-wide settings. */
export type ClusterSettings = components["schemas"]["ClusterSettingListResponse"];

/**
 * The prefix of a cluster's own reads, each a call to the cluster with the user's certificate
 * (apart from the directory's `["clusters", ...]`, which reads only the UI's store).
 */
export function clusterKey(id: number) {
    return ["cluster", id] as const;
}

function meKey(id: number) {
    return [...clusterKey(id), "me"] as const;
}

/**
 * The user's rights on a cluster. The backend keeps them per session and reads them again after a
 * denial, so they are read once here and again only when asked ({@link useRefreshMe}) or after a
 * denial that changed them.
 *
 * @param id the cluster
 * @param enabled false where the user has no usable certificate there: nothing is called
 */
export function useMe(id: number, enabled = true) {
    return useQuery({
        queryKey: meKey(id),
        queryFn: () => read(api.GET("/api/clusters/{id}/me", { params: { path: { id } } })),
        staleTime: Infinity,
        enabled,
    });
}

/** Reads the rights from the cluster again, past the backend's copy: the access box's refresh. */
export function useRefreshMe(id: number) {
    const client = useQueryClient();
    const [refreshing, setRefreshing] = useState(false);
    const refresh = useCallback(async () => {
        setRefreshing(true);

        try {
            const me = await read(
                api.GET("/api/clusters/{id}/me", {
                    params: { path: { id }, query: { refresh: true } },
                }),
            );
            client.setQueryData(meKey(id), me);
        } finally {
            setRefreshing(false);
        }
    }, [client, id]);
    return { refresh, refreshing };
}

/** Reads the rights again after a denial that changed them (the problem's `rightsChanged`). */
export function useRightsChanged(id: number) {
    const client = useQueryClient();
    return useCallback(() => client.invalidateQueries({ queryKey: meKey(id) }), [client, id]);
}

/** The cluster's health, with every node. */
export function useHealth(id: number, enabled: boolean) {
    return useQuery({
        queryKey: [...clusterKey(id), "health"],
        queryFn: () => read(api.GET("/api/clusters/{id}/health", { params: { path: { id } } })),
        enabled,
    });
}

/** The cluster's nodes. */
export function useNodes(id: number, enabled: boolean) {
    return useQuery({
        queryKey: [...clusterKey(id), "nodes"],
        queryFn: () => read(api.GET("/api/clusters/{id}/nodes", { params: { path: { id } } })),
        enabled,
    });
}

/** One node's own health, asked of that node. */
export function useNodeHealth(id: number, nodeId: number, enabled: boolean) {
    return useQuery({
        queryKey: [...clusterKey(id), "nodes", nodeId, "health"],
        queryFn: () =>
            read(
                api.GET("/api/clusters/{id}/nodes/{nodeId}/health", {
                    params: { path: { id, nodeId } },
                }),
            ),
        enabled,
    });
}

/** The cluster's data groups. */
export function useGroups(id: number, enabled: boolean) {
    return useQuery({
        queryKey: [...clusterKey(id), "groups"],
        queryFn: () => read(api.GET("/api/clusters/{id}/groups", { params: { path: { id } } })),
        enabled,
    });
}

/** The cluster-wide settings. */
export function useSettings(id: number, enabled: boolean) {
    return useQuery({
        queryKey: [...clusterKey(id), "settings"],
        queryFn: () => read(api.GET("/api/clusters/{id}/settings", { params: { path: { id } } })),
        enabled,
    });
}
