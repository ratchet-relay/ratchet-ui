import { useQuery } from "@tanstack/react-query";
import { api, read } from "../api/client";

/** The sign-in methods anyone may read: what the sign-in pages offer. */
export function useSignInMethods() {
    return useQuery({
        queryKey: ["auth", "methods"],
        queryFn: () => read(api.GET("/api/auth/methods")),
    });
}
