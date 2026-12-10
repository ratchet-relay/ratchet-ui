import { http, HttpResponse } from "msw";
import { afterEach, describe, expect, it, vi } from "vitest";
import { endUnlock, lockState, resetLock, type UnlockPrompt } from "../session/lock";
import { problem, server } from "../test/server";
import { api, done, read } from "./client";
import { ApiProblem, NO_ANSWER } from "./problem";

describe("the API client", () => {
    it("reads a body", async () => {
        server.use(
            http.get("/api/setup", () =>
                HttpResponse.json({ mode: "done", steps: [], next: null }),
            ),
        );

        const setup = await read(api.GET("/api/setup"));

        expect(setup.mode).toBe("done");
    });

    it("sends the CSRF token from its cookie on a write, not on a read", async () => {
        const seen: (string | null)[] = [];
        server.use(
            http.get("/api/session", ({ request }) => {
                seen.push(request.headers.get("X-XSRF-TOKEN"));
                return problem({ status: 401, title: "Unauthorized", reason: "notSignedIn" });
            }),
            http.post("/api/session/logout", ({ request }) => {
                seen.push(request.headers.get("X-XSRF-TOKEN"));
                return new HttpResponse(null, { status: 204 });
            }),
        );
        document.cookie = "XSRF-TOKEN=token-1";

        await expect(read(api.GET("/api/session"))).rejects.toBeInstanceOf(ApiProblem);
        await done(api.POST("/api/session/logout"));

        expect(seen).toEqual([null, "token-1"]);
    });

    it("throws the problem of an error answer", async () => {
        server.use(
            http.post("/api/session/logout", () =>
                problem({ status: 403, title: "Forbidden", reason: "denied" }),
            ),
        );

        const thrown = await done(api.POST("/api/session/logout")).catch((e: unknown) => e);

        expect(thrown).toBeInstanceOf(ApiProblem);
        expect((thrown as ApiProblem).status).toBe(403);
        expect((thrown as ApiProblem).is("denied")).toBe(true);
    });

    it("throws a problem with no status when nothing answers", async () => {
        server.use(http.get("/api/setup", () => HttpResponse.error()));

        const thrown = await read(api.GET("/api/setup")).catch((e: unknown) => e);

        expect(thrown).toBeInstanceOf(ApiProblem);
        expect((thrown as ApiProblem).status).toBe(NO_ANSWER);
    });
});

/** The backend's answer when the session's keys are locked. */
function locked(unlockWith: string[] = ["passphrase"]) {
    return problem({
        status: 423,
        title: "Locked",
        detail: "unlock with your passphrase first",
        reason: "locked",
        unlockWith,
    });
}

/** The unlock dialog, once a call has opened it. */
async function prompt(): Promise<UnlockPrompt> {
    return vi.waitFor(() => {
        const open = lockState().prompt;

        if (open === null) {
            throw new Error("no unlock asked");
        }

        return open;
    });
}

describe("the API client and locked keys", () => {
    afterEach(() => {
        resetLock();
    });

    it("asks to unlock on a 423, then sends the call once more with its body and token", async () => {
        const seen: [string | null, unknown][] = [];
        server.use(
            http.put("/api/session/passphrase", async ({ request }) => {
                seen.push([request.headers.get("X-XSRF-TOKEN"), await request.json()]);
                return seen.length === 1 ? locked() : new HttpResponse(null, { status: 204 });
            }),
        );
        document.cookie = "XSRF-TOKEN=token-1";

        const call = done(
            api.PUT("/api/session/passphrase", { body: { passphrase: "a long passphrase" } }),
        );
        const asked = await prompt();
        expect(asked.methods).toEqual({ passkey: false, passphrase: true });
        expect(asked.waiting).toBe(true);
        expect(lockState().locked).toBe(true);
        endUnlock(true);
        await call;

        const sent: [string | null, unknown] = ["token-1", { passphrase: "a long passphrase" }];
        expect(seen).toEqual([sent, sent]);
        expect(lockState()).toMatchObject({ locked: false, prompt: null });
    });

    it("gives the caller the 423 when the user cancels", async () => {
        let calls = 0;
        server.use(
            http.get("/api/clusters", () => {
                calls++;
                return locked(["passkey", "passphrase"]);
            }),
        );

        const call = read(api.GET("/api/clusters")).catch((e: unknown) => e);
        expect((await prompt()).methods).toEqual({ passkey: true, passphrase: true });
        endUnlock(false);
        const thrown = await call;

        expect(thrown).toBeInstanceOf(ApiProblem);
        expect((thrown as ApiProblem).is("locked")).toBe(true);
        expect(calls).toBe(1);
        expect(lockState()).toMatchObject({ locked: true, prompt: null });
    });

    it("shares one dialog between the calls waiting, and reruns each", async () => {
        let calls = 0;
        server.use(
            http.get("/api/clusters", () => (++calls <= 2 ? locked() : HttpResponse.json([]))),
        );

        const first = read(api.GET("/api/clusters"));
        const asked = await prompt();
        const second = read(api.GET("/api/clusters"));
        await vi.waitFor(() => {
            expect(calls).toBe(2);
        });
        expect(lockState().prompt?.id).toBe(asked.id);
        endUnlock(true);

        expect(await first).toEqual([]);
        expect(await second).toEqual([]);
        expect(calls).toBe(4);
    });

    it("reruns a call once only: a second 423 goes to the caller", async () => {
        let calls = 0;
        server.use(
            http.get("/api/clusters", () => {
                calls++;
                return locked();
            }),
        );

        const call = read(api.GET("/api/clusters")).catch((e: unknown) => e);
        await prompt();
        endUnlock(true);

        expect(((await call) as ApiProblem).status).toBe(423);
        expect(calls).toBe(2);
        expect(lockState().prompt).toBeNull();
    });

    it("leaves a 423 with another reason to the caller", async () => {
        server.use(
            http.get("/api/clusters", () =>
                problem({ status: 423, title: "Locked", reason: "state" }),
            ),
        );

        const thrown = await read(api.GET("/api/clusters")).catch((e: unknown) => e);

        expect((thrown as ApiProblem).is("state")).toBe(true);
        expect(lockState().prompt).toBeNull();
    });
});
