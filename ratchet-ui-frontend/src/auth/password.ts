/** The most bytes the backend hashes (bcrypt). */
const MAX_PASSWORD_BYTES = 72;
/** The backend's password rule: 8 to 64 characters, no whitespace, a-z, A-Z, a digit, a symbol. */
const RULE = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^a-zA-Z0-9\s])\S{8,64}$/;

/** The rule in words, as a new password field's help. */
export const PASSWORD_HELP =
    "8 to 64 characters: upper and lower case letters, a digit and a symbol.";

/** What is wrong with a new password and its repeat, checked in order, or null. */
export function passwordProblem(password: string, again: string): string | null {
    if (!RULE.test(password)) {
        return "The password needs 8 to 64 characters with no spaces, including a lower case letter, an upper case letter, a digit and a symbol.";
    }

    if (new TextEncoder().encode(password).length > MAX_PASSWORD_BYTES) {
        return `The password is too long: at most ${String(MAX_PASSWORD_BYTES)} bytes.`;
    }

    if (password !== again) {
        return "The passwords do not match.";
    }

    return null;
}

/** Whether text looks like an e-mail address (the backend checks it fully). */
export function looksLikeEmail(text: string): boolean {
    return /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(text.trim());
}
