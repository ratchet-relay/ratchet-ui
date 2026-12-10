import { useMutation, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { api, read } from "../api/client";
import { ApiProblem } from "../api/problem";
import { say } from "../auth/words";
import type {
    PasskeyProblem,
    UnlockFailure,
    UnlockMethod,
} from "../components/UnlockDialog/UnlockDialog";
import { failureOf, get, isBrowserRefusal, type OptionsJson } from "../webauthn/webauthn";
import { takeUnlockState, type UnlockState } from "./lock";

/** How an unlock asks: the method, and the passphrase typed for that one. */
type Unlock = { method: "passkey" } | { method: "passphrase"; passphrase: string };

/** What the last failed try shows. */
export interface UnlockShown {
    passkeyProblem: PasskeyProblem | null;
    wrongPassphrase: boolean;
    failure: UnlockFailure | null;
}

/** An unlock in progress, and what its last try shows. */
export interface Unlocking extends UnlockShown {
    /** The method whose unlock runs, or null. */
    busy: UnlockMethod | null;
    withPasskey: () => void;
    withPassphrase: (passphrase: string) => void;
    /** Forgets the last try (a new opening starts clean). */
    reset: () => void;
}

interface UnlockHandlers {
    /** The keys are unlocked: the lock store already holds the new state. */
    onUnlocked: () => void;
    /** The session is gone (401): boot sends the user to sign in. */
    onSignedOut: () => void;
}

const NOTHING_SHOWN: UnlockShown = { passkeyProblem: null, wrongPassphrase: false, failure: null };

/**
 * Unlocks the session's keys, with the passkey in the backend's ceremony or with the passphrase,
 * for the unlock dialog and the sign-in's unlock step. On success the lock store takes the new
 * state and the queries that failed on locked keys load again.
 */
export function useUnlock({ onUnlocked, onSignedOut }: UnlockHandlers): Unlocking {
    const queryClient = useQueryClient();
    const unlock = useMutation({
        mutationFn: unlockWith,
        onSuccess: (state) => {
            takeUnlockState(state);
            void reloadLocked(queryClient);
            onUnlocked();
        },
        onError: (error) => {
            if (signedOut(error)) {
                onSignedOut();
            }
        },
    });
    const shown =
        unlock.isError && !signedOut(unlock.error)
            ? failed(unlock.error, unlock.variables.method)
            : NOTHING_SHOWN;
    return {
        ...shown,
        busy: unlock.isPending ? unlock.variables.method : null,
        withPasskey: () => {
            unlock.mutate({ method: "passkey" });
        },
        withPassphrase: (passphrase) => {
            unlock.mutate({ method: "passphrase", passphrase });
        },
        reset: unlock.reset,
    };
}

function signedOut(error: unknown): boolean {
    return error instanceof ApiProblem && error.status === 401;
}

/** Unlocks the session's keys: the passkey in the backend's ceremony, or the passphrase. */
async function unlockWith(unlock: Unlock): Promise<UnlockState> {
    if (unlock.method === "passphrase") {
        const body = { method: "passphrase", passphrase: unlock.passphrase };
        return read(api.POST("/api/session/unlock", { body }));
    }

    const options = await read(api.POST("/api/session/unlock/options"));
    const used = await get(options.publicKey as OptionsJson);
    const body = { method: "passkey", credential: used.credential, prf: used.prf };
    return read(api.POST("/api/session/unlock", { body }));
}

/** What a failed unlock shows. */
function failed(error: unknown, method: UnlockMethod): UnlockShown {
    if (isBrowserRefusal(error)) {
        const problem = failureOf(error) === "failedCert" ? "untrustedCertificate" : "refused";
        return { ...NOTHING_SHOWN, passkeyProblem: problem };
    }

    if (method === "passphrase" && error instanceof ApiProblem && error.is("unlockFailed")) {
        return { ...NOTHING_SHOWN, wrongPassphrase: true };
    }

    if (error instanceof ApiProblem && error.is("limited")) {
        return { ...NOTHING_SHOWN, failure: TOO_MANY };
    }

    const detail = say(error, {
        unlockFailed: "That passkey does not unlock your keys.",
        noUnlockMethod: "That passkey does not unlock your keys.",
        webauthnFailed: "The passkey's answer did not check out. Try again.",
    });
    return { ...NOTHING_SHOWN, failure: { title: "Not unlocked", detail } };
}

const TOO_MANY: UnlockFailure = {
    title: "Too many tries",
    detail: "Unlocking pauses after five failed tries. Wait a minute, then try again.",
};

/** Loads again the queries whose last answer was locked keys (their callers canceled the unlock). */
async function reloadLocked(queryClient: QueryClient): Promise<void> {
    await queryClient.refetchQueries({
        predicate: (query) => {
            const error = query.state.error;
            return error instanceof ApiProblem && error.status === 423 && error.is("locked");
        },
    });
}
