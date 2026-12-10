import type { Reason } from "../api/values";
import { describeFailure } from "../components/ErrorState/failure";

/**
 * What a failed call says to the user: the page's own words for the reasons it knows, else the
 * backend's detail; without an answer, that Ratchet UI could not be reached.
 */
export function say(error: unknown, words: Partial<Record<Reason, string>>): string {
    const failure = describeFailure(error);

    if (failure.reason === null) {
        return `${failure.title}. ${failure.detail ?? ""}`.trim();
    }

    return words[failure.reason as Reason] ?? failure.detail ?? failure.title;
}
