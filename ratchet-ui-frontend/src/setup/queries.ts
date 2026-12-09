import { useQuery } from "@tanstack/react-query";
import { api, read } from "../api/client";

/** The query key of `GET /api/setup/login-methods`. */
export const METHODS_KEY = ["setup", "login-methods"] as const;

/** The query key of `GET /api/session` in the wizard (the first account, once made). */
export const SESSION_KEY = ["session"] as const;

/** The query key of `GET /api/setup/authentication`. */
export const AUTHENTICATION_KEY = ["setup", "authentication"] as const;

/** The login methods, presets included. */
export function useLoginMethods() {
    return useQuery({
        queryKey: METHODS_KEY,
        queryFn: () => read(api.GET("/api/setup/login-methods")),
    });
}

/** The allowed domains, and whether local accounts are on. */
export function useAuthenticationSettings() {
    return useQuery({
        queryKey: AUTHENTICATION_KEY,
        queryFn: () => read(api.GET("/api/setup/authentication")),
    });
}
