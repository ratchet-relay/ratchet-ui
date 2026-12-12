import { useQuery } from "@tanstack/react-query";
import { api, read } from "../api/client";
import type { components } from "../api/schema.gen";

/** A banner every page shows, as `GET /api/banners` sends it. */
export type BannerItem = components["schemas"]["BannerResponse"];

/** The banners' query key: read again when the user's rights are (a lost UI admin is one). */
export const BANNERS_KEY = ["banners"] as const;

/** How often the banners are read again (u5.md section 8: every 60 s). */
const POLL_MS = 60_000;

/** The banners for the signed-in user, read at sign-in and every 60 s. */
export function useBanners() {
    return useQuery({
        queryKey: BANNERS_KEY,
        queryFn: () => read(api.GET("/api/banners")),
        refetchInterval: POLL_MS,
    });
}
