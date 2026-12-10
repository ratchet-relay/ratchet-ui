import { useEffect, useState } from "react";

/** Why a provider sign-in that came back refused was refused, by the backend's reason. */
const REFUSED: Record<string, string> = {
    domain: "Your email address's domain is not among the allowed domains. Ask an admin to add it.",
    emailNotVerified:
        "The provider did not confirm your email address, and the allowed domains need it.",
    disabled: "That account is disabled.",
    methodOff: "That sign-in method is off.",
};

/**
 * What a provider sign-in left in the address when it came back refused or failed (`?signin=`,
 * before the `#`), read once and then taken out of the address.
 */
export function useSignInResult(): string | null {
    const [result] = useState(() => {
        const query = new URLSearchParams(window.location.search);
        const signin = query.get("signin");

        if (signin === null) {
            return null;
        }

        const reason = query.get("reason") ?? "";
        return signin === "refused"
            ? (REFUSED[reason] ?? "The sign-in was refused.")
            : "The sign-in did not complete. Try again, or check the provider's settings.";
    });
    useEffect(() => {
        if (result !== null) {
            const url = window.location.pathname + window.location.hash;
            window.history.replaceState(window.history.state, "", url);
        }
    }, [result]);
    return result;
}
