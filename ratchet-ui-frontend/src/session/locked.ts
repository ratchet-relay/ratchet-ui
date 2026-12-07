import { useSyncExternalStore } from "react";

/**
 * Whether a call answered 423 `locked`: the session no longer holds the user's data key. The shell
 * shows it; the unlock dialog and the retry come with F3.
 */
let locked = false;
const listeners = new Set<() => void>();

export function setLocked(value: boolean): void {
    if (locked === value) {
        return;
    }

    locked = value;
    listeners.forEach((listener) => {
        listener();
    });
}

function subscribe(listener: () => void): () => void {
    listeners.add(listener);
    return () => listeners.delete(listener);
}

/** Whether the session is known to be locked. */
export function useLocked(): boolean {
    return useSyncExternalStore(subscribe, () => locked);
}
