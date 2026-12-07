import type { components } from "./schema.gen";
import type { Reason } from "./values";

/** The problem-details body (RFC 9457) the backend sends with every error answer. */
export type ProblemBody = components["schemas"]["Problem"];

/** The status of an {@link ApiProblem} made when no answer came (the server could not be reached). */
export const NO_ANSWER = 0;

/**
 * An answer outside 2xx, as one error every call throws: the problem body when the backend sent
 * one, else a problem made from the status alone (a proxy's error page), or {@link NO_ANSWER} when
 * nothing came back.
 */
export class ApiProblem extends Error {
    readonly status: number;
    readonly reason: string | null;
    readonly retryable: boolean;
    /** Seconds from a `Retry-After` header, when the answer had one. */
    readonly retryAfter: number | null;
    readonly body: ProblemBody;

    constructor(body: ProblemBody, retryAfter: number | null = null) {
        super(body.detail ?? body.title);
        this.name = "ApiProblem";
        this.status = body.status;
        this.reason = body.reason ?? null;
        this.retryable = body.retryable ?? false;
        this.retryAfter = retryAfter;
        this.body = body;
    }

    /**
     * Whether the backend gave this reason. Takes only reasons the backend has, so a misspelled
     * one fails the type check.
     */
    is(reason: Reason): boolean {
        return this.reason === reason;
    }

    /**
     * The problem of an answer outside 2xx.
     *
     * @param response the answer
     * @param body its body as read: a problem when the backend sent `application/problem+json`
     */
    static of(response: Response, body: unknown): ApiProblem {
        const retryAfter = seconds(response.headers.get("Retry-After"));
        const type = response.headers.get("Content-Type") ?? "";

        if (type.startsWith("application/problem+json") && isProblem(body)) {
            return new ApiProblem(body, retryAfter);
        }

        const title = response.statusText === "" ? `HTTP ${response.status}` : response.statusText;
        return new ApiProblem({ status: response.status, title }, retryAfter);
    }

    /** The problem when no answer came: the network failed or the server is down. */
    static noAnswer(cause: unknown): ApiProblem {
        const problem = new ApiProblem({
            status: NO_ANSWER,
            title: "The server cannot be reached.",
        });
        problem.cause = cause;
        return problem;
    }
}

function isProblem(body: unknown): body is ProblemBody {
    return (
        typeof body === "object" &&
        body !== null &&
        "status" in body &&
        typeof body.status === "number" &&
        "title" in body &&
        typeof body.title === "string"
    );
}

/** A `Retry-After` in seconds; an HTTP date (which the backend never sends) counts as none. */
function seconds(header: string | null): number | null {
    if (header === null || !/^\d+$/.test(header.trim())) {
        return null;
    }

    return Number(header.trim());
}
