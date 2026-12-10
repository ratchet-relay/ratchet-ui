/**
 * Whether this tab owes the user the unlock step: set when the sign-in page shows, so it holds
 * across a provider's round trip (`sessionStorage`: this tab only), and dropped once the step is
 * done, skipped, or not needed (the session came unlocked, or the user has no way to unlock).
 */
const KEY = "ratchet.unlockStep";

/** Marks that the next sign-in in this tab ends with the unlock step. */
export function expectUnlockStep(): void {
    sessionStorage.setItem(KEY, "1");
}

/** Whether a sign-in in this tab still owes the unlock step. */
export function unlockStepExpected(): boolean {
    return sessionStorage.getItem(KEY) !== null;
}

/** Forgets the unlock step: done, skipped or not needed. */
export function dropUnlockStep(): void {
    sessionStorage.removeItem(KEY);
}
