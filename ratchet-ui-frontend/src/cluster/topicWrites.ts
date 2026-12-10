import { useQueryClient } from "@tanstack/react-query";
import { useCallback } from "react";
import { api, read } from "../api/client";
import type { components } from "../api/schema.gen";
import { clusterKey } from "./queries";

/** A topic to create; what is left out takes the server's default. */
export type TopicCreate = components["schemas"]["TopicCreateRequest"];

/** A settings change: the version read, and only the settings that change. */
export type TopicEdit = components["schemas"]["TopicAlterRequest"];

/** What a settings change does, or did; also the `impact` of a 409 `confirmReduction`. */
export type TopicChange = components["schemas"]["TopicAlterResponse"];

/** What dropping a topic removes, or removed. */
export type TopicDrop = components["schemas"]["TopicDropResponse"];

/** What an extensions change does, or did. */
export type ExtensionChange = components["schemas"]["TopicExtensionResponse"];

/** An extensions change: the version read, and what to enable and disable. */
export type ExtensionEdit = components["schemas"]["TopicExtensionRequest"];

/** Creates a topic. */
export function createTopic(id: number, body: TopicCreate) {
    return read(api.POST("/api/clusters/{id}/topics", { params: { path: { id } }, body }));
}

/** Changes a topic's settings, or previews the change (`dryRun`). */
export function alterTopic(id: number, name: string, body: TopicEdit, dryRun: boolean) {
    return read(
        api.PATCH("/api/clusters/{id}/topics/{name}", {
            params: { path: { id, name }, query: { dryRun } },
            body,
        }),
    );
}

/** Enables and disables a topic's extensions, or previews it (`dryRun`). */
export function changeExtensions(id: number, name: string, body: ExtensionEdit, dryRun: boolean) {
    return read(
        api.PUT("/api/clusters/{id}/topics/{name}/extensions", {
            params: { path: { id, name }, query: { dryRun } },
            body,
        }),
    );
}

/** Drops a topic (`confirm` names it again), or previews what goes (`dryRun`, no confirm). */
export function dropTopic(id: number, name: string, dryRun: boolean) {
    const query = dryRun ? { dryRun } : { confirm: name };
    return read(
        api.DELETE("/api/clusters/{id}/topics/{name}", { params: { path: { id, name }, query } }),
    );
}

/** Reads the topics again after a write: the list and every topic page under it. */
export function useTopicsChanged(id: number) {
    const client = useQueryClient();
    return useCallback(
        () => client.invalidateQueries({ queryKey: [...clusterKey(id), "topics"] }),
        [client, id],
    );
}
