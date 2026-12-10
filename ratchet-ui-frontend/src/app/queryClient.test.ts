import { describe, expect, it, vi } from "vitest";
import { ApiProblem, NO_ANSWER } from "../api/problem";
import { onProblem, retry, retryDelay } from "./queryClient";

function problem(status: number, reason?: string, retryable?: boolean): ApiProblem {
    return new ApiProblem({ status, title: "t", reason, retryable });
}

describe("onProblem", () => {
    it.each([
        ["a lost session", problem(401, "notSignedIn")],
        ["setup not finished", problem(503)],
        ["recovery", problem(503, "recovery")],
    ])("runs boot again on %s", (_name, error) => {
        const reboot = vi.fn();

        onProblem(error, reboot);

        expect(reboot).toHaveBeenCalledOnce();
    });

    it.each([
        ["a retryable cluster answer", problem(503, "retry", true)],
        ["a denial", problem(403, "denied")],
        ["locked keys the user did not unlock", problem(423, "locked")],
        ["something not a problem", new Error("x")],
    ])("leaves %s to the screen", (_name, error) => {
        const reboot = vi.fn();

        onProblem(error, reboot);

        expect(reboot).not.toHaveBeenCalled();
    });
});

describe("retry", () => {
    it("tries a retryable answer and no answer again, three times at most", () => {
        expect(retry(0, problem(503, "retry", true))).toBe(true);
        expect(retry(2, problem(NO_ANSWER))).toBe(true);
        expect(retry(3, problem(503, "retry", true))).toBe(false);
    });

    it("does not try other answers again", () => {
        expect(retry(0, problem(503, "issuerUnavailable", false))).toBe(false);
        expect(retry(0, problem(409, "staleVersion"))).toBe(false);
        expect(retry(0, new Error("x"))).toBe(false);
    });

    it("waits as Retry-After says, else doubles", () => {
        expect(retryDelay(0, new ApiProblem({ status: 503, title: "t" }, 2))).toBe(2000);
        expect(retryDelay(2, problem(NO_ANSWER))).toBe(4000);
    });
});
