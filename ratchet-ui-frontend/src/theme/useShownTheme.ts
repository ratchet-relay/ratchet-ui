import { useSyncExternalStore } from "react";

/** The theme the page shows: the one pinned by `data-theme` on `<html>`, else the system's. */
export type ShownTheme = "light" | "dark";

const DARK = "(prefers-color-scheme: dark)";

/** Calls back when the system's scheme or the pinned theme changes. */
function subscribe(changed: () => void): () => void {
    const media = typeof window.matchMedia === "function" ? window.matchMedia(DARK) : null;
    media?.addEventListener("change", changed);
    const pinned = new MutationObserver(changed);
    pinned.observe(document.documentElement, { attributes: true, attributeFilter: ["data-theme"] });
    return () => {
        media?.removeEventListener("change", changed);
        pinned.disconnect();
    };
}

function shown(): ShownTheme {
    const pinned = document.documentElement.dataset.theme;

    if (pinned === "light" || pinned === "dark") {
        return pinned;
    }

    return typeof window.matchMedia === "function" && window.matchMedia(DARK).matches
        ? "dark"
        : "light";
}

/** The theme the page shows now, for what CSS cannot switch (the logo's file). */
export function useShownTheme(): ShownTheme {
    return useSyncExternalStore(subscribe, shown);
}
