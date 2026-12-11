import { describe, expect, it } from "vitest";
import { ApiProblem } from "../../api/problem";
import { describeFailure } from "./failure";

describe("describeFailure", () => {
    it("gives the backend's title, detail and reason", () => {
        const problem = new ApiProblem({
            status: 409,
            title: "Conflict",
            detail: "That name is taken.",
            reason: "exists",
        });

        expect(describeFailure(problem)).toEqual({
            title: "Conflict",
            detail: "That name is taken.",
            reason: "exists",
        });
    });

    it("says a route rule's refusal in the page's words", () => {
        const problem = new ApiProblem({
            status: 403,
            title: "Forbidden",
            detail: "this session may not do this",
            reason: "notAllowed",
        });

        expect(describeFailure(problem)).toEqual({
            title: "You're not allowed to do this",
            detail: "Your session may not do this. Reload the page to see what you may do now.",
            reason: "notAllowed",
        });
    });

    it("says a missing or old CSRF token means reloading the page", () => {
        const problem = new ApiProblem({
            status: 403,
            title: "Forbidden",
            detail: "the CSRF token is missing or does not match the session",
            reason: "csrfToken",
        });

        expect(describeFailure(problem)).toEqual({
            title: "This page is out of date",
            detail: "Its security token is missing or old. Reload the page, then try again.",
            reason: "csrfToken",
        });
    });

    it("says a 403 with no reason is a refusal, never that Ratchet UI could not be reached", () => {
        const problem = new ApiProblem({ status: 403, title: "Forbidden" });

        expect(describeFailure(problem)).toEqual({
            title: "You're not allowed to do this",
            detail: "Ratchet UI refused it (403 Forbidden). Reload the page to see what you may do now.",
            reason: null,
        });
    });

    it.each([502, 503, 504])(
        "says a proxy's %i page means Ratchet UI could not be reached",
        (status) => {
            const problem = new ApiProblem({ status, title: `HTTP ${String(status)}` });

            expect(describeFailure(problem)).toEqual({
                title: "Could not reach Ratchet UI",
                detail: `A proxy answered HTTP ${String(status)}. Try again shortly.`,
                reason: null,
            });
        },
    );

    it("names any other answer without a reason, the backend's own 503 included", () => {
        const problem = new ApiProblem({
            status: 503,
            title: "Service Unavailable",
            detail: "setup is not finished",
        });

        expect(describeFailure(problem)).toEqual({
            title: "Ratchet UI could not do this",
            detail: "It answered 503 Service Unavailable. Try again; if it keeps happening, tell whoever runs Ratchet UI.",
            reason: null,
        });
    });

    it("says Ratchet UI could not be reached when no answer came, or the call threw", () => {
        const unreachable = {
            title: "Could not reach Ratchet UI",
            detail: "Check your connection, then try again.",
            reason: null,
        };

        expect(describeFailure(ApiProblem.noAnswer(new TypeError("fetch failed")))).toEqual(
            unreachable,
        );
        expect(describeFailure(new Error("boom"))).toEqual(unreachable);
    });
});
