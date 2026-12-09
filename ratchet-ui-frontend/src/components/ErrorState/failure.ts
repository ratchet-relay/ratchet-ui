import { ApiProblem } from "../../api/problem";

/** What a failed call says to the user. */
export interface Failure {
    title: string;
    detail: string | undefined;
    /** The problem's reason; null when no problem body came back. */
    reason: string | null;
}

/**
 * Describes what a call threw. With the backend's problem: its title, detail and reason. Without
 * one (no answer, a proxy's page, a thrown error): that Ratchet UI could not be reached.
 */
export function describeFailure(error: unknown): Failure {
    if (error instanceof ApiProblem && error.reason !== null) {
        return {
            title: error.body.title,
            detail: error.body.detail ?? undefined,
            reason: error.reason,
        };
    }

    return {
        title: "Could not reach Ratchet UI",
        detail: "Check your connection, then try again.",
        reason: null,
    };
}
