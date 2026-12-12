import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useCallback, useState } from "react";
import { api, read } from "../api/client";
import type { components } from "../api/schema.gen";
import { CLUSTERS_KEY } from "../clusters/queries";
import { BANNERS_KEY } from "../layout/banners";
import { useReboot } from "../session/useBoot";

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

/** One topic, with what the user's rules allow on it (`can`). */
export type Topic = components["schemas"]["TopicResponse"];

/** A look at one message of a topic, as the server picks it (not always the newest). */
export type TopicSample = components["schemas"]["TopicSampleResponse"];

/** The ACL rules the user may see, the table's version and which view they have. */
export type AclTable = components["schemas"]["AclTableResponse"];

/** One ACL rule. */
export type AclRule = components["schemas"]["AclRuleResponse"];

/** How much of a message the Sample message card asks for first: the server's default, 64 KB. */
export const SAMPLE_BYTES = 64 * 1024;

/** The most a sample may ask for: 1 MB. */
export const MAX_SAMPLE_BYTES = 1024 * 1024;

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

/**
 * Reads again what the UI builds from the user's stored rights, once the backend has read them
 * again: the directory (the certificate's `adminAll`: Edit, the issuer's actions), boot (the
 * session's `admin` and `canAddCluster`) and the banners (a lost UI admin).
 */
function useRightsRead() {
    const client = useQueryClient();
    const reboot = useReboot();
    return useCallback(
        () =>
            Promise.all([
                client.invalidateQueries({ queryKey: CLUSTERS_KEY }),
                client.invalidateQueries({ queryKey: BANNERS_KEY }),
                reboot(),
            ]),
        [client, reboot],
    );
}

/**
 * Reads the rights from the cluster again, past the backend's copy: the access box's refresh. Then
 * reads again what is built from them ({@link useRightsRead}), and the cluster's own reads, so a
 * section the old rights withheld loads.
 */
export function useRefreshMe(id: number) {
    const client = useQueryClient();
    const rightsRead = useRightsRead();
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
            await Promise.all([
                rightsRead(),
                client.invalidateQueries({
                    queryKey: clusterKey(id),
                    predicate: (query) => query.queryKey[2] !== "me",
                }),
            ]);
        } finally {
            setRefreshing(false);
        }
    }, [client, id, rightsRead]);
    return { refresh, refreshing };
}

/**
 * Reads the rights again after a denial that changed them (the problem's `rightsChanged`), and
 * what is built from them ({@link useRightsRead}). Not the cluster's own reads: the denied one
 * would be asked again, and every section follows the new rights anyway.
 */
export function useRightsChanged(id: number) {
    const client = useQueryClient();
    const rightsRead = useRightsRead();
    return useCallback(
        () => Promise.all([client.invalidateQueries({ queryKey: meKey(id) }), rightsRead()]),
        [client, id, rightsRead],
    );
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

/** The topics the user's certificate may see; the cluster filters them. */
export function useTopics(id: number, enabled: boolean) {
    return useQuery({
        queryKey: [...clusterKey(id), "topics"],
        queryFn: () => read(api.GET("/api/clusters/{id}/topics", { params: { path: { id } } })),
        enabled,
    });
}

/** One topic. */
export function useTopic(id: number, name: string, enabled: boolean) {
    return useQuery({
        queryKey: [...clusterKey(id), "topics", name],
        queryFn: () =>
            read(
                api.GET("/api/clusters/{id}/topics/{name}", {
                    params: { path: { id, name } },
                }),
            ),
        enabled,
    });
}

/**
 * One message of the topic, as the server picks it, at most `budgetBytes` of it; null when the topic holds none (204).
 *
 * @param budgetBytes how much to ask for, {@link SAMPLE_BYTES} first
 * @param enabled false without consume on the topic: nothing is called
 */
export function useTopicSample(id: number, name: string, budgetBytes: number, enabled: boolean) {
    return useQuery({
        queryKey: [...clusterKey(id), "topics", name, "sample", budgetBytes],
        queryFn: () => sample(id, name, budgetBytes),
        enabled,
    });
}

async function sample(id: number, name: string, budgetBytes: number): Promise<TopicSample | null> {
    const call = api.GET("/api/clusters/{id}/topics/{name}/sample", {
        params: { path: { id, name }, query: { budgetBytes } },
    });

    if ((await call).response.status === 204) {
        return null;
    }

    return read(call);
}

/** The ACL rules the user may see. */
export function useAcls(id: number) {
    return useQuery({
        queryKey: [...clusterKey(id), "acls"],
        queryFn: () => read(api.GET("/api/clusters/{id}/acls", { params: { path: { id } } })),
    });
}

/** The ACL rules whose topic pattern covers one topic. */
export function useTopicAcls(id: number, name: string, enabled: boolean) {
    return useQuery({
        queryKey: [...clusterKey(id), "topics", name, "acls"],
        queryFn: () =>
            read(
                api.GET("/api/clusters/{id}/topics/{name}/acls", {
                    params: { path: { id, name } },
                }),
            ),
        enabled,
    });
}
