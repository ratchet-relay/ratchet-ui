import { useQuery, useQueryClient } from "@tanstack/react-query";
import { api, read } from "../api/client";
import type { SetupStatus } from "./screens";

/** The query key of `GET /api/setup` inside the wizard. */
export const SETUP_STATUS_KEY = ["setup", "status"] as const;

/** `GET /api/setup`: the steps and where each stands. */
export function useSetupStatus() {
    return useQuery({
        queryKey: SETUP_STATUS_KEY,
        queryFn: () => read(api.GET("/api/setup")),
    });
}

/** Keeps a step's answer (the setup state after it) as the wizard's status. */
export function useStatusAnswer(): (status: SetupStatus) => void {
    const queryClient = useQueryClient();
    return (status) => {
        queryClient.setQueryData(SETUP_STATUS_KEY, status);
    };
}
