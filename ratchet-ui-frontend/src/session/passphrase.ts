const MIN_PASSPHRASE = 12;
const MAX_PASSPHRASE = 200;

/** The backend's passphrase rule, as a new passphrase field's help. */
export const PASSPHRASE_HELP = "12 to 200 characters. Not your sign-in password.";

/** Why a passphrase cannot be set as typed (the backend also refuses the password), or null. */
export function passphraseProblem(passphrase: string, again: string): string | null {
    if (passphrase.length < MIN_PASSPHRASE) {
        return `The passphrase needs at least ${MIN_PASSPHRASE} characters.`;
    }

    if (passphrase.length > MAX_PASSPHRASE) {
        return `The passphrase has at most ${MAX_PASSPHRASE} characters.`;
    }

    return passphrase === again ? null : "The two passphrases do not match.";
}
