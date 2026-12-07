import { describe, expect, it } from "vitest";
import { ApiProblem, NO_ANSWER } from "./problem";

function answer(status: number, type: string, headers: Record<string, string> = {}): Response {
    return new Response(null, { status, headers: { "Content-Type": type, ...headers } });
}

describe("ApiProblem", () => {
    it("takes the problem body the backend sent", () => {
        const body = { status: 409, title: "Conflict", detail: "changed", reason: "staleVersion" };

        const problem = ApiProblem.of(answer(409, "application/problem+json"), body);

        expect(problem.status).toBe(409);
        expect(problem.reason).toBe("staleVersion");
        expect(problem.is("staleVersion")).toBe(true);
        expect(problem.is("conflict")).toBe(false);
        expect(problem.message).toBe("changed");
        expect(problem.body).toEqual(body);
    });

    it("reads Retry-After in seconds and the retryable flag", () => {
        const body = { status: 503, title: "Unavailable", reason: "retry", retryable: true };

        const problem = ApiProblem.of(
            answer(503, "application/problem+json", { "Retry-After": "2" }),
            body,
        );

        expect(problem.retryable).toBe(true);
        expect(problem.retryAfter).toBe(2);
    });

    it("makes a problem from the status when the body is not one", () => {
        const problem = ApiProblem.of(answer(502, "text/html"), "<html>Bad gateway</html>");

        expect(problem.status).toBe(502);
        expect(problem.reason).toBeNull();
        expect(problem.retryable).toBe(false);
        expect(problem.message).toBe("HTTP 502");
    });

    it("does not trust a problem type without the problem fields", () => {
        const problem = ApiProblem.of(answer(500, "application/problem+json"), { oops: true });

        expect(problem.status).toBe(500);
        expect(problem.reason).toBeNull();
    });

    it("says when no answer came", () => {
        const cause = new TypeError("Failed to fetch");

        const problem = ApiProblem.noAnswer(cause);

        expect(problem.status).toBe(NO_ANSWER);
        expect(problem.cause).toBe(cause);
    });
});
