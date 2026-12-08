import { useQuery } from "@tanstack/react-query";
import { api, read } from "../api/client";

/** `GET /api/setup/environment`: what the app was started with. */
export function useEnvironment() {
    return useQuery({
        queryKey: ["setup", "environment"],
        queryFn: () => read(api.GET("/api/setup/environment")),
    });
}
