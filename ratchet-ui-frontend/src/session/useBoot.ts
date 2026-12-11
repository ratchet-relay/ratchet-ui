import { useQueryClient } from "@tanstack/react-query";
import { useCallback } from "react";
import { useRevalidator, useRouteLoaderData } from "react-router";
import { BOOT_KEY, type Boot } from "./boot";

/** The id of the root route, whose loader answers {@link Boot}. */
export const ROOT_ROUTE = "root";

/** Where the app stands, as the root route's loader found it. */
export function useBoot(): Boot {
    const boot = useRouteLoaderData<Boot>(ROOT_ROUTE);

    if (boot === undefined) {
        throw new Error("useBoot outside the root route");
    }

    return boot;
}

/**
 * Runs boot again: forgets its answer and reloads the root route. The function stays the same
 * across renders (React Router's `revalidate` does), so an effect may depend on it.
 */
export function useReboot(): () => Promise<void> {
    const queryClient = useQueryClient();
    const { revalidate } = useRevalidator();
    return useCallback(async () => {
        queryClient.removeQueries({ queryKey: BOOT_KEY });
        await revalidate();
    }, [queryClient, revalidate]);
}
