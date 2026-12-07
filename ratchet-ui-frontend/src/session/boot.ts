import { api, read } from "../api/client";
import { ApiProblem } from "../api/problem";
import type { components } from "../api/schema.gen";
import type { InstallMode } from "../api/values";

export type Session = components["schemas"]["SessionResponse"];

/**
 * Where the app stands, from `GET /api/setup`, `GET /api/recovery` and `GET /api/session`, in that
 * order (each asked only when the one before leaves the question open).
 */
export type Boot =
    /** Setup is not finished: the wizard. */
    | { kind: "setup" }
    /** Setup waits for the first cluster: only the first account signs in, then adds it. */
    | { kind: "clusterStep"; session: Session | null }
    /** Recovery is running and this session is not its claimed account. */
    | { kind: "recovery" }
    /** No session. */
    | { kind: "signedOut" }
    /** A session; `recoveryAccount` when it is the account claimed by the running recovery. */
    | { kind: "signedIn"; session: Session; recoveryAccount: boolean };

/** The query key of the boot answer; invalidated whenever a problem shows the mode changed. */
export const BOOT_KEY = ["boot"] as const;

/** Asks the backend where the app stands. */
export async function fetchBoot(): Promise<Boot> {
    const setup = await read(api.GET("/api/setup"));

    if ((setup.mode as InstallMode) === "setup") {
        return { kind: "setup" };
    }

    if ((setup.mode as InstallMode) === "cluster") {
        return { kind: "clusterStep", session: await fetchSession() };
    }

    const recovery = await read(api.GET("/api/recovery"));
    const session = await fetchSession();

    if (recovery.running) {
        const claimed = recovery.claimed?.id;

        if (session === null || claimed !== session.id) {
            return { kind: "recovery" };
        }

        return { kind: "signedIn", session, recoveryAccount: true };
    }

    if (session === null) {
        return { kind: "signedOut" };
    }

    return { kind: "signedIn", session, recoveryAccount: false };
}

/** The session, or null when there is none (401). */
async function fetchSession(): Promise<Session | null> {
    try {
        return await read(api.GET("/api/session"));
    } catch (e) {
        if (e instanceof ApiProblem && e.status === 401) {
            return null;
        }

        throw e;
    }
}

/** The pages anyone may open without a session. */
const SIGNED_OUT_PATHS = [
    "/sign-in",
    "/register",
    "/forgot-password",
    "/reset-password",
    "/confirm-email",
];

/** The page of a session that may do only one thing (F3 fills it). */
export const LIMITED_PATH = "/limited";

/**
 * Where the app must go from a path, or null to stay.
 *
 * @param boot where the app stands
 * @param path the path after `#`, such as `/c/1/topics`
 * @param search its query, with the `?`, or empty
 */
export function target(boot: Boot, path: string, search = ""): string | null {
    switch (boot.kind) {
        case "setup":
            return under(path, "/setup") && path !== "/setup/cluster" ? null : "/setup";
        case "clusterStep":
            if (boot.session === null) {
                return SIGNED_OUT_PATHS.includes(path) ? null : "/sign-in";
            }

            return path === "/setup/cluster" ? null : "/setup/cluster";
        case "recovery":
            return under(path, "/recovery") ? null : "/recovery";
        case "signedOut":
            return SIGNED_OUT_PATHS.includes(path) ? null : signIn(path, search);
        case "signedIn":
            return signedIn(boot.session, path);
    }
}

function signedIn(session: Session, path: string): string | null {
    if (limited(session)) {
        return path === LIMITED_PATH ? null : LIMITED_PATH;
    }

    const elsewhere =
        path === LIMITED_PATH ||
        SIGNED_OUT_PATHS.includes(path) ||
        under(path, "/setup") ||
        under(path, "/recovery");
    return elsewhere ? "/" : null;
}

/**
 * Whether the session may only clear one thing first: a password an admin set, or an account
 * waiting for approval. (An address to confirm limits a session too, but `GET /api/session` does
 * not say so yet: F3.)
 */
export function limited(session: Session): boolean {
    return session.mustChangePassword || session.state === "pending";
}

function signIn(path: string, search: string): string {
    if (path === "/") {
        return "/sign-in";
    }

    return `/sign-in?next=${encodeURIComponent(path + search)}`;
}

function under(path: string, root: string): boolean {
    return path === root || path.startsWith(`${root}/`);
}
