import { api, read } from "../api/client";
import { ApiProblem } from "../api/problem";
import type { components } from "../api/schema.gen";
import type { Blocked, InstallMode } from "../api/values";
import { nextOf } from "./next";

export type Session = components["schemas"]["SessionResponse"];

/**
 * Where the app stands, from `GET /api/setup`, `GET /api/recovery` and `GET /api/session`, in that
 * order (each asked only when the one before leaves the question open).
 */
export type Boot =
    /** The app cannot use its database or master key: only the problem shows. */
    | { kind: "blocked"; reason: Blocked }
    /** Setup is not finished: the wizard. */
    | { kind: "setup" }
    /** Recovery is running and this session is not its claimed account. */
    | { kind: "recovery" }
    /** No session. */
    | { kind: "signedOut" }
    /**
     * A session; `recoveryAccount` when it is the account claimed by the running recovery;
     * `firstCluster` while no cluster exists yet (install mode `cluster`).
     */
    | { kind: "signedIn"; session: Session; recoveryAccount: boolean; firstCluster: boolean };

/** The query key of the boot answer; invalidated whenever a problem shows the mode changed. */
export const BOOT_KEY = ["boot"] as const;

/** Asks the backend where the app stands. */
export async function fetchBoot(): Promise<Boot> {
    const setup = await read(api.GET("/api/setup"));

    const blocked = setup.blocked ?? null;

    if (blocked !== null) {
        return { kind: "blocked", reason: blocked as Blocked };
    }

    if ((setup.mode as InstallMode) === "setup") {
        return { kind: "setup" };
    }

    // Mode `cluster` (the first cluster not added yet) runs as `done`: everyone signs in, and the
    // session's `canAddCluster` says who may add it.
    const firstCluster = (setup.mode as InstallMode) === "cluster";
    const recovery = await read(api.GET("/api/recovery"));
    const session = await fetchSession();

    if (recovery.running) {
        const claimed = recovery.claimed?.id;

        if (session === null || claimed !== session.id) {
            return { kind: "recovery" };
        }

        return { kind: "signedIn", session, recoveryAccount: true, firstCluster };
    }

    if (session === null) {
        return { kind: "signedOut" };
    }

    return { kind: "signedIn", session, recoveryAccount: false, firstCluster };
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

/** The pages a mail links to: anyone may open them, signed in or not, limited or not. */
const LINK_PATHS = ["/reset-password", "/confirm-email"];

/** The page of a session that may do only one thing. */
export const LIMITED_PATH = "/limited";

/** The last step of a sign-in whose keys are still locked: unlock them, or skip. */
export const UNLOCK_PATH = "/unlock";

/**
 * Where the app must go from a path, or null to stay.
 *
 * @param boot where the app stands
 * @param path the path after `#`, such as `/c/1/topics`
 * @param search its query, with the `?`, or empty
 * @param kept where a provider sign-in was to go (`next.ts`), or null
 * @param unlockStep a sign-in in this tab owes the unlock step (`unlockStep.ts`)
 */
export function target(
    boot: Boot,
    path: string,
    search = "",
    kept: string | null = null,
    unlockStep = false,
): string | null {
    switch (boot.kind) {
        case "blocked":
            return null;
        case "setup":
            return under(path, "/setup") ? null : "/setup";
        case "recovery":
            return under(path, "/recovery") ? null : "/recovery";
        case "signedOut":
            return SIGNED_OUT_PATHS.includes(path) ? null : signIn(path, search);
        case "signedIn":
            return signedIn(boot.session, path, search, kept, unlockStep);
    }
}

function signedIn(
    session: Session,
    path: string,
    search: string,
    kept: string | null,
    unlockStep: boolean,
) {
    if (LINK_PATHS.includes(path)) {
        return null;
    }

    if (limited(session)) {
        return path === LIMITED_PATH ? null : LIMITED_PATH;
    }

    // The step's page stays while the keys are locked, so leaving it is the page's own move.
    if (path === UNLOCK_PATH && mustUnlock(session)) {
        return null;
    }

    if (unlockStep && mustUnlock(session)) {
        return unlockThen(appTarget(session, path, search, kept) ?? path + search);
    }

    return appTarget(session, path, search, kept);
}

/** Where a session that can use the app goes from a path: elsewhere, or null to stay. */
function appTarget(session: Session, path: string, search: string, kept: string | null) {
    if (path === "/sign-in") {
        const next = nextOf(search);
        return next !== null && shows(session, next) ? next : "/";
    }

    if (path === "/" && kept !== null && shows(session, kept)) {
        return kept;
    }

    const elsewhere =
        path === LIMITED_PATH ||
        path === UNLOCK_PATH ||
        SIGNED_OUT_PATHS.includes(path) ||
        under(path, "/setup") ||
        under(path, "/recovery");
    return elsewhere ? "/" : null;
}

/**
 * Whether the session may only clear one thing first: an address to confirm, a password an admin
 * set, or an account waiting for approval.
 */
export function limited(session: Session): boolean {
    return session.mustConfirmEmail || session.mustChangePassword || session.state === "pending";
}

/** Whether the session's keys are locked and the user has a way to unlock them. */
export function mustUnlock(session: Session): boolean {
    const { unlocked, passkeys, passphrase } = session.unlock;
    return !unlocked && (passkeys > 0 || passphrase);
}

/** The unlock step, then on to where the session was going. */
function unlockThen(to: string): string {
    return to === "/" ? UNLOCK_PATH : `${UNLOCK_PATH}?next=${encodeURIComponent(to)}`;
}

/**
 * Whether a session goes on to a path (with its query) as it is: one it would send elsewhere, such
 * as setup or sign-in, is no place to go on to, nor the start page itself.
 */
function shows(session: Session, next: string): boolean {
    const path = next.split("?")[0] ?? next;
    return path !== "/" && signedIn(session, path, "", null, false) === null;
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
