import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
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
