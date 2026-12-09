import { ApiProblem } from "../api/problem";

/** The token step's address when this browser must open setup again. */
export const TOKEN_AGAIN = "/setup/token?again=1";

/**
 * Whether a setup call was refused because this browser has no setup session: it ended after 30
 * minutes idle, another browser opened setup, or the app restarted (a new token). The first
 * account's own refusal is not this.
 */
export function needsToken(error: unknown): boolean {
    if (!(error instanceof ApiProblem)) {
        return false;
    }

    return error.status === 401 || (error.status === 403 && !error.is("firstAccount"));
}
