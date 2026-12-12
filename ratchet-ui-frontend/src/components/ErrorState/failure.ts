import { ApiProblem, NO_ANSWER } from "../../api/problem";
import type { Reason } from "../../api/values";

/** What a failed call says to the user. */
export interface Failure {
    title: string;
    detail: string | undefined;
    /** The problem's reason; null when no problem body came back. */
    reason: string | null;
}

/** The statuses a proxy in front of Ratchet UI answers with when it cannot reach it. */
const PROXY_STATUSES = new Set([502, 503, 504]);

/** A refusal by Spring Security's route rules, in the page's words. */
const NOT_ALLOWED = {
    title: "You're not allowed to do this",
    detail: "Your session may not do this. Reload the page to see what you may do now.",
};

/**
 * The page's own words for reasons whose backend detail is not written for the user: the two
 * refusals of Spring Security's route rules and CSRF check.
 */
const WORDS: Partial<Record<Reason, { title: string; detail: string }>> = {
    notAllowed: NOT_ALLOWED,
    csrfToken: {
        title: "This page is out of date",
        detail: "Its security token is missing or old. Reload the page, then try again.",
    },
};

/**
 * Describes what a call threw. With the backend's problem: its title, detail and reason (the
 * page's words for a refusal or a stale CSRF token). With an answer but no reason: a refusal (403)
 * says so; a proxy's 502, 503 or 504 page says Ratchet UI could not be reached; any other names
 * the answer. Without an answer (or a thrown error): that Ratchet UI could not be reached.
 */
export function describeFailure(error: unknown): Failure {
    if (!(error instanceof ApiProblem) || error.status === NO_ANSWER) {
        return {
            title: "Could not reach Ratchet UI",
            detail: "Check your connection, then try again.",
            reason: null,
        };
    }

    if (error.reason !== null) {
        const words = WORDS[error.reason as Reason];
        return {
            title: words?.title ?? error.body.title,
            detail: words?.detail ?? error.body.detail ?? undefined,
            reason: error.reason,
        };
    }

    const answer = answered(error);

    if (error.status === 403) {
        return {
            title: NOT_ALLOWED.title,
            detail: `Ratchet UI refused it (${answer}). Reload the page to see what you may do now.`,
            reason: null,
        };
    }

    // Not a problem the backend wrote (it always gives a detail): a proxy's page.
    if (PROXY_STATUSES.has(error.status) && error.body.detail == null) {
        return {
            title: "Could not reach Ratchet UI",
            detail: `A proxy answered ${answer}. Try again shortly.`,
            reason: null,
        };
    }

    return {
        title: "Ratchet UI could not do this",
        detail: `It answered ${answer}. Try again; if it keeps happening, tell whoever runs Ratchet UI.`,
        reason: null,
    };
}

/**
 * An answer's status and title, such as "502 Bad Gateway"; a title made from the status alone
 * ("HTTP 502") as is.
 */
function answered(problem: ApiProblem): string {
    const title = problem.body.title;
    return title.startsWith("HTTP ") ? title : `${String(problem.status)} ${title}`;
}
