import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { ApiProblem } from "../api/problem";
import { session } from "../test/fixtures";
import { problem, server } from "../test/server";
import { type Boot, fetchBoot, type Session, target } from "./boot";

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

    it("stops at the problem while the database or master key cannot be used", async () => {
        server.use(
            http.get("/api/setup", () =>
                HttpResponse.json({
                    mode: "setup",
                    steps: [],
                    next: null,
                    blocked: "databaseUnreachable",
                }),
            ),
        );

        expect(await fetchBoot()).toEqual({ kind: "blocked", reason: "databaseUnreachable" });
    });

    it("runs as done while the first cluster waits", async () => {
        backend("cluster", null, session({ canAddCluster: true }));

        expect(await fetchBoot()).toEqual({
            kind: "signedIn",
            session: session({ canAddCluster: true }),
            recoveryAccount: false,
            firstCluster: true,
        });
    });

    it("signs out as done while the first cluster waits", async () => {
        backend("cluster", null, null);

        expect(await fetchBoot()).toEqual({ kind: "signedOut" });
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
            firstCluster: false,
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
            firstCluster: false,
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
    const signedIn: Boot = {
        kind: "signedIn",
        session: session(),
        recoveryAccount: false,
        firstCluster: false,
    };

    it.each<[string, Boot, string, string | null]>([
        ["setup stays in the wizard", { kind: "setup" }, "/setup/masterKey", null],
        ["setup sends elsewhere to the wizard", { kind: "setup" }, "/clusters", "/setup"],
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
                firstCluster: false,
            },
            "/clusters",
            "/limited",
        ],
        [
            "an account waiting for approval is limited",
            {
                kind: "signedIn",
                session: session({ state: "pending" }),
                recoveryAccount: false,
                firstCluster: false,
            },
            "/limited",
            null,
        ],
    ])("%s", (_name, boot, path, expected) => {
        const search = path === "/c/1/topics" ? "?q=x" : "";

        expect(target(boot, path, search)).toBe(expected);
    });
});

describe("target after signing in", () => {
    function signedInAs(change: Partial<Session> = {}): Boot {
        return {
            kind: "signedIn",
            session: session(change),
            recoveryAccount: false,
            firstCluster: false,
        };
    }

    it("goes on to next from sign-in", () => {
        expect(target(signedInAs(), "/sign-in", "?next=%2Fc%2F1%2Ftopics%3Fq%3Dx")).toBe(
            "/c/1/topics?q=x",
        );
    });

    it("takes no next that leaves the app", () => {
        expect(target(signedInAs(), "/sign-in", "?next=%2F%2Fevil.example")).toBe("/");
        expect(target(signedInAs(), "/sign-in", "?next=https%3A%2F%2Fevil.example")).toBe("/");
    });

    it("goes on only to a page the session shows", () => {
        expect(target(signedInAs(), "/sign-in", "?next=%2Fsetup%2Ftoken%3Fagain%3D1")).toBe("/");
        expect(target(signedInAs(), "/sign-in", "?next=%2Flimited")).toBe("/");
        expect(target(signedInAs(), "/", "", "/setup/token?again=1")).toBeNull();
        expect(target(signedInAs(), "/", "", "/")).toBeNull();
    });

    it("goes where a provider sign-in was to go, from the start page only", () => {
        expect(target(signedInAs(), "/", "", "/clusters")).toBe("/clusters");
        expect(target(signedInAs(), "/clusters", "", "/c/1/topics")).toBeNull();
    });

    it("limits a session whose address waits for its link", () => {
        expect(target(signedInAs({ mustConfirmEmail: true }), "/", "")).toBe("/limited");
        expect(target(signedInAs({ mustConfirmEmail: true }), "/limited", "")).toBeNull();
    });

    describe("the unlock step", () => {
        const locked = { unlock: { unlocked: false, passkeys: 0, passphrase: true } };

        it("comes first after a sign-in whose keys are locked, then where it was going", () => {
            const boot = signedInAs(locked);

            expect(target(boot, "/sign-in", "?next=%2Fclusters%3Fq%3Dx", null, true)).toBe(
                "/unlock?next=%2Fclusters%3Fq%3Dx",
            );
            expect(target(boot, "/", "", "/c/1/topics", true)).toBe(
                "/unlock?next=%2Fc%2F1%2Ftopics",
            );
            expect(target(boot, "/clusters", "", null, true)).toBe("/unlock?next=%2Fclusters");
            expect(target(boot, "/sign-in", "", null, true)).toBe("/unlock");
            expect(target(boot, "/unlock", "?next=%2Fclusters", null, true)).toBeNull();
        });

        it("is not owed once done or skipped, nor to keys unlocked or no way to unlock", () => {
            expect(target(signedInAs(locked), "/clusters", "", null, false)).toBeNull();
            expect(target(signedInAs(locked), "/unlock", "", null, false)).toBeNull();
            expect(target(signedInAs(), "/unlock", "", null, false)).toBe("/");
            expect(target(signedInAs(), "/clusters", "", null, true)).toBeNull();
            const none = { unlock: { unlocked: false, passkeys: 0, passphrase: false } };
            expect(target(signedInAs(none), "/clusters", "", null, true)).toBeNull();
        });

        it("waits until a limited session is cleared", () => {
            const boot = signedInAs({ ...locked, mustChangePassword: true });

            expect(target(boot, "/clusters", "", null, true)).toBe("/limited");
        });
    });

    it.each(["/confirm-email", "/reset-password"])("lets anyone open %s", (path) => {
        expect(target({ kind: "signedOut" }, path, "?token=t")).toBeNull();
        expect(target(signedInAs(), path, "?token=t")).toBeNull();
        expect(target(signedInAs({ mustConfirmEmail: true }), path, "?token=t")).toBeNull();
    });
});
