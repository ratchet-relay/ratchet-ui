/**
 * Where to go after signing in. The sign-in page reads it from its address (`?next=`); a provider
 * sign-in leaves the app, so the page keeps it in `sessionStorage` (this tab only) for the return,
 * where it is used once.
 */
const KEY = "ratchet.next";

/** Whether a path is one of the app's own (`/...`, never `//host` or `/\host`). */
export function inApp(path: string | null): path is string {
    return path !== null && /^\/(?![/\\])/.test(path);
}

/** The `next` of a query (with its `?`), when it is a path of the app's own. */
export function nextOf(search: string): string | null {
    const next = new URLSearchParams(search).get("next");
    return inApp(next) ? next : null;
}

/** Keeps where to go after a provider sign-in, or forgets it when there is none. */
export function keepNext(path: string | null): void {
    if (inApp(path)) {
        sessionStorage.setItem(KEY, path);
    } else {
        sessionStorage.removeItem(KEY);
    }
}

/** The path kept for after a provider sign-in, if any. */
export function keptNext(): string | null {
    const kept = sessionStorage.getItem(KEY);
    return inApp(kept) ? kept : null;
}

/** Forgets the kept path once used. */
export function dropNext(): void {
    sessionStorage.removeItem(KEY);
}
