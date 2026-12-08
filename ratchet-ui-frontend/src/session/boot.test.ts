import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { ApiProblem } from "../api/problem";
import { session } from "../test/fixtures";
import { problem, server } from "../test/server";
import { type Boot, fetchBoot, target } from "./boot";

function backend(mode: string, recovery: object | null, signedIn: object | null): void {
    server.use(
        http.get("/api/setup", () => HttpResponse.json({ mode, steps: [], next: null })),
        http.get("/api/recovery", () => HttpResponse.json(recovery ?? { running: false })),
        http.get("/api/session", () =>
            signedIn === null
                ? problem({ status: 401, title: "Unauthorized", reason: "notSignedIn" })
                : HttpResponse.json(signedIn),
        ),
    );
}

describe("fetchBoot", () => {
    it("stops at setup while setup runs", async () => {
        backend("setup", null, null);

        expect(await fetchBoot()).toEqual({ kind: "setup" });
    });

    it("gives the cluster step with the session, if any", async () => {
        backend("cluster", null, session());

        expect(await fetchBoot()).toEqual({ kind: "clusterStep", session: session() });
    });

    it("sees no session as signed out", async () => {
        backend("done", null, null);

        expect(await fetchBoot()).toEqual({ kind: "signedOut" });
    });

    it("sees a session as signed in", async () => {
        backend("done", null, session());

        expect(await fetchBoot()).toEqual({
            kind: "signedIn",
            session: session(),
            recoveryAccount: false,
        });
    });

    it("sends everyone but the claimed account to recovery", async () => {
        backend("done", { running: true, claimed: { id: 99 } }, session());

        expect(await fetchBoot()).toEqual({ kind: "recovery" });
    });

    it("knows the recovery account by the claimed id", async () => {
        backend("done", { running: true, claimed: { id: 7 } }, session());

        expect(await fetchBoot()).toEqual({
            kind: "signedIn",
            session: session(),
            recoveryAccount: true,
        });
    });

    it("throws what is not a missing session", async () => {
        server.use(
            http.get("/api/setup", () => problem({ status: 500, title: "Internal Server Error" })),
        );

        await expect(fetchBoot()).rejects.toBeInstanceOf(ApiProblem);
    });
});

describe("target", () => {
    const signedIn: Boot = { kind: "signedIn", session: session(), recoveryAccount: false };

    it.each<[string, Boot, string, string | null]>([
        ["setup stays in the wizard", { kind: "setup" }, "/setup/masterKey", null],
        ["setup sends elsewhere to the wizard", { kind: "setup" }, "/clusters", "/setup"],
        ["setup has no cluster step yet", { kind: "setup" }, "/setup/cluster", "/setup"],
        [
            "the cluster step signs in first",
            { kind: "clusterStep", session: null },
            "/setup/cluster",
            "/sign-in",
        ],
        [
            "the cluster step's sign-in stays",
            { kind: "clusterStep", session: null },
            "/sign-in",
            null,
        ],
        [
            "the first account goes to the cluster step",
            { kind: "clusterStep", session: session() },
            "/",
            "/setup/cluster",
        ],
        ["recovery sends everything to recovery", { kind: "recovery" }, "/", "/recovery"],
        ["signed out goes to sign-in", { kind: "signedOut" }, "/", "/sign-in"],
        [
            "signed out keeps where it was going",
            { kind: "signedOut" },
            "/c/1/topics",
            "/sign-in?next=%2Fc%2F1%2Ftopics%3Fq%3Dx",
        ],
        ["signed out may register", { kind: "signedOut" }, "/register", null],
        ["signed in stays", signedIn, "/c/1/topics", null],
        ["signed in leaves sign-in", signedIn, "/sign-in", "/"],
        ["signed in leaves setup", signedIn, "/setup", "/"],
        ["signed in has no limited page", signedIn, "/limited", "/"],
        [
            "a password to change limits the session",
            {
                kind: "signedIn",
                session: session({ mustChangePassword: true }),
                recoveryAccount: false,
            },
            "/clusters",
            "/limited",
        ],
        [
            "an account waiting for approval is limited",
            { kind: "signedIn", session: session({ state: "pending" }), recoveryAccount: false },
            "/limited",
            null,
        ],
    ])("%s", (_name, boot, path, expected) => {
        const search = path === "/c/1/topics" ? "?q=x" : "";

        expect(target(boot, path, search)).toBe(expected);
    });
});
