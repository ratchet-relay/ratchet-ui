import { useSyncExternalStore } from "react";
import type { components } from "../api/schema.gen";

/** The session's unlock state, as `GET /api/session` and `POST /api/session/unlock` give it. */
export type UnlockState = components["schemas"]["UnlockResponse"];

/** What the user can unlock with. */
export interface UnlockMethods {
    passkey: boolean;
    passphrase: boolean;
}

/** The unlock dialog while it is open. */
export interface UnlockPrompt {
    /** Tells one opening from the next. */
    id: number;
    /** The methods it offers. */
    methods: UnlockMethods;
    /** A call met locked keys and runs again once they are unlocked. */
    waiting: boolean;
}

/** Whether the session's keys are locked, what unlocks them, and the unlock dialog if open. */
export interface LockState {
    /** The session does not hold the user's data key. */
    locked: boolean;
    methods: UnlockMethods;
    prompt: UnlockPrompt | null;
}

const NO_METHODS: UnlockMethods = { passkey: false, passphrase: false };

let state: LockState = { locked: false, methods: NO_METHODS, prompt: null };
let opened = 0;
/** The answers the open dialog owes: one per call (or button) waiting on it. */
let waiters: ((unlocked: boolean) => void)[] = [];
const listeners = new Set<() => void>();

function change(next: Partial<LockState>): void {
    state = { ...state, ...next };
    listeners.forEach((listener) => {
        listener();
    });
}

/** Whether the user has a way to unlock (without one, nothing locks). */
export function hasMethod(methods: UnlockMethods): boolean {
    return methods.passkey || methods.passphrase;
}

/**
 * Takes the session's unlock state from the backend: at boot, and after an unlock.
 *
 * @param unlock the state; locked only when the user has a method that unlocks
 */
export function takeUnlockState(unlock: UnlockState): void {
    const methods = { passkey: unlock.passkeys > 0, passphrase: unlock.passphrase };
    change({ locked: !unlock.unlocked && hasMethod(methods), methods });
}

/** Marks the session locked, or not: the user locked it, or a call met locked keys. */
export function setLocked(value: boolean): void {
    if (state.locked !== value) {
        change({ locked: value });
    }
}

/**
 * Asks the user to unlock: opens the unlock dialog, or joins the one already open, so every call
 * waiting shares one dialog.
 *
 * @param methods what the dialog offers (a 423 names them); the session's when left out
 * @param waiting a call waits on the answer, to run again
 * @returns whether the keys got unlocked; false when the user canceled
 */
export function askUnlock(methods?: UnlockMethods, waiting = false): Promise<boolean> {
    const offered = methods ?? state.methods;
    const open = state.prompt;

    if (open === null && !hasMethod(offered)) {
        return Promise.resolve(false);
    }

    const answer = new Promise<boolean>((resolve) => {
        waiters.push(resolve);
    });
    const prompt =
        open === null
            ? { id: ++opened, methods: offered, waiting }
            : { ...open, waiting: open.waiting || waiting };
    change({ locked: true, methods: open === null ? offered : state.methods, prompt });
    return answer;
}

/**
 * Closes the unlock dialog and answers everyone waiting on it.
 *
 * @param unlocked the keys got unlocked: the waiting calls run again; else they get their 423
 */
export function endUnlock(unlocked: boolean): void {
    const answered = waiters;
    waiters = [];
    change(unlocked ? { locked: false, prompt: null } : { prompt: null });
    answered.forEach((resolve) => {
        resolve(unlocked);
    });
}

/** Back to the state before boot, any open dialog canceled (between tests). */
export function resetLock(): void {
    endUnlock(false);
    change({ locked: false, methods: NO_METHODS });
}

function subscribe(listener: () => void): () => void {
    listeners.add(listener);
    return () => listeners.delete(listener);
}

/** The lock state now. */
export function lockState(): LockState {
    return state;
}

/** The lock state, kept current. */
export function useLockState(): LockState {
    return useSyncExternalStore(subscribe, lockState);
}

/** Whether the session is known to be locked. */
export function useLocked(): boolean {
    return useLockState().locked;
}
