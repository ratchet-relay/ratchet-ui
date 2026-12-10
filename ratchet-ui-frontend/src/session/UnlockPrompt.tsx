import { useMutation, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { api, read } from "../api/client";
import { ApiProblem } from "../api/problem";
import { say } from "../auth/words";
import {
    UnlockDialog,
    type PasskeyProblem,
    type UnlockFailure,
    type UnlockMethod,
} from "../components/UnlockDialog/UnlockDialog";
import { failureOf, get, isBrowserRefusal, type OptionsJson } from "../webauthn/webauthn";
import { endUnlock, takeUnlockState, useLockState, type UnlockState } from "./lock";

/** How an unlock asks: the method, and the passphrase typed for that one. */
type Unlock = { method: "passkey" } | { method: "passphrase"; passphrase: string };

/** What the dialog shows of the last try, for the opening it was made in. */
interface Shown {
    prompt: number;
    passkeyProblem: PasskeyProblem | null;
    wrongPassphrase: boolean;
    failure: UnlockFailure | null;
}

const NOTHING_SHOWN = { passkeyProblem: null, wrongPassphrase: false, failure: null };

/**
 * The one unlock dialog of the app, opened through `lock.ts` (a call that met locked keys, the lock
 * button, the locked notice). Runs the passkey ceremony or sends the passphrase; on success the
 * waiting calls run again, and queries that failed on locked keys load again.
 */
export function UnlockPrompt() {
    const { prompt } = useLockState();
    const queryClient = useQueryClient();
    const [shown, setShown] = useState<Shown>({ prompt: 0, ...NOTHING_SHOWN });
    const view = prompt !== null && shown.prompt === prompt.id ? shown : NOTHING_SHOWN;
    const unlock = useMutation({
        mutationFn: unlockWith,
        onSuccess: (state) => {
            takeUnlockState(state);
            endUnlock(state.unlocked);
            void reloadLocked(queryClient);
        },
        onError: (error, tried) => {
            // The session is gone: boot sends the user to sign in, and the waiting calls get theirs.
            if (error instanceof ApiProblem && error.status === 401) {
                endUnlock(false);
                return;
            }

            if (prompt !== null) {
                setShown({ prompt: prompt.id, ...failed(error, tried.method) });
            }
        },
    });
    const busy: UnlockMethod | null = unlock.isPending ? unlock.variables.method : null;
    return (
        <UnlockDialog
            open={prompt !== null}
            onCancel={() => {
                endUnlock(false);
            }}
            waiting={prompt?.waiting ?? false}
            passkey={prompt?.methods.passkey ?? false}
            passphrase={prompt?.methods.passphrase ?? false}
            busy={busy}
            passkeyProblem={view.passkeyProblem}
            wrongPassphrase={view.wrongPassphrase}
            failure={view.failure}
            onPasskey={() => {
                unlock.mutate({ method: "passkey" });
            }}
            onPassphrase={(passphrase) => {
                unlock.mutate({ method: "passphrase", passphrase });
            }}
        />
    );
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

/** What the dialog shows after a failed unlock. */
function failed(error: unknown, method: UnlockMethod): Omit<Shown, "prompt"> {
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
