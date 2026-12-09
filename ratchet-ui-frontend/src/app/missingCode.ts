/** Where the time of the last reload for a missing code file is kept, per tab. */
export const RELOADED_AT = "ratchet-ui.reloadedForMissingCode";

/** How long after one reload a missing file is left to the error page instead of reloading again. */
export const RELOAD_WAIT_MS = 10_000;

/** What {@link reloadWhenCodeIsMissing} needs of the window. */
export type ReloadTarget = Pick<Window, "addEventListener" | "sessionStorage" | "location">;

/**
 * Reloads the page when a page's code file cannot be fetched. Each build names its files anew and
 * the jar holds only its own, so a tab opened before an upgrade asks for files that are gone; a
 * reload fetches the new page (never cached), which names the new files. Once only per
 * {@link RELOAD_WAIT_MS}: a file missing from the build itself reaches the error page rather than
 * reloading forever. Vite raises `vite:preloadError` for a dynamic import that fails.
 *
 * @param target the window
 */
export function reloadWhenCodeIsMissing(target: ReloadTarget = window): void {
    target.addEventListener("vite:preloadError", () => {
        const now = Date.now();
        const last = Number(target.sessionStorage.getItem(RELOADED_AT) ?? 0);

        if (now - last < RELOAD_WAIT_MS) {
            return;
        }

        target.sessionStorage.setItem(RELOADED_AT, String(now));
        target.location.reload();
    });
}
