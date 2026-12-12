import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import type { ProblemBody } from "../api/problem";

/**
 * The fake backend of the unit tests; each test adds its handlers with `server.use`. One answer
 * stands for every test: no banners, which the signed-in shell reads; a test of a banner adds its
 * own.
 */
export const server = setupServer(
    http.get("/api/banners", () => HttpResponse.json({ banners: [] })),
);

/** A problem answer as the backend sends it. */
export function problem(
    body: ProblemBody,
    headers: Record<string, string> = {},
): HttpResponse<ProblemBody> {
    return HttpResponse.json(body, {
        status: body.status,
        headers: { "Content-Type": "application/problem+json", ...headers },
    });
}
