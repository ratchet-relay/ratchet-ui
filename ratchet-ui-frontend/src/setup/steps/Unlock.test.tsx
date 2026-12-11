import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { problem, server } from "../../test/server";
import { renderApp, setupStatus } from "../../test/setupApp";

/** The fake backend: the first account's unlock methods, and whether setup finished. */
let passkeys = 0;
let passphrase = false;
let finished = false;
let warnings: string[] = [];

function session() {
    return {
        id: 1,
        name: "Ana Ruiz",
        email: "ana@corp.example",
        emailVerified: true,
        state: "active",
        localEmail: "ana@example.com",
        methods: [],
        setup: !finished,
        mustChangePassword: false,
        mustConfirmEmail: false,
        admin: false,
        canAddCluster: true,
        pendingEmail: null,
        unlock: { unlocked: true, passkeys, passphrase },
    };
}

function bytes(...values: number[]): ArrayBuffer {
    return new Uint8Array(values).buffer;
}

/** A credential as the browser gives it, for either ceremony. */
function credential(kind: "create" | "get", prf: ArrayBuffer | null) {
    const response =
        kind === "create"
            ? {
                  clientDataJSON: bytes(1),
                  attestationObject: bytes(2),
                  getTransports: () => ["internal"],
              }
            : {
                  clientDataJSON: bytes(1),
                  authenticatorData: bytes(3),
                  signature: bytes(4),
                  userHandle: bytes(5),
              };
    return {
        id: "AQID",
        rawId: bytes(1, 2, 3),
        type: "public-key",
        authenticatorAttachment: "platform",
        response,
        getClientExtensionResults: () =>
            kind === "create"
                ? { credProps: { rk: true }, prf: { enabled: prf !== null } }
                : prf === null
                  ? {}
                  : { prf: { results: { first: prf } } },
    };
}

const browser = { create: vi.fn(), get: vi.fn() };

beforeEach(() => {
    passkeys = 0;
    passphrase = false;
    finished = false;
    warnings = [];
    browser.create.mockReset();
    browser.get.mockReset();
    Object.defineProperty(navigator, "credentials", { value: browser, configurable: true });
    server.use(
        http.get("/api/setup", () =>
            HttpResponse.json(
                finished
                    ? { ...setupStatus(8), mode: "cluster" }
                    : setupStatus(passkeys > 0 || passphrase ? 8 : 7),
            ),
        ),
        http.get("/api/setup/environment", () =>
            HttpResponse.json({
                configFile: "/etc/ratchet-ui/ratchet-ui.yml",
                publicUrl: "https://ratchet.corp.example",
                port: 8443,
                https: true,
                certificate: { warnings },
                database: null,
                masterKeyId: "3fa94c1e0b7d22a1",
            }),
        ),
        http.get("/api/session", () => HttpResponse.json(session())),
        http.get("/api/recovery", () => HttpResponse.json({ running: false })),
        // The Clusters page the step finishes on, before the first cluster.
        http.get("/api/clusters", () => HttpResponse.json([])),
    );
});

afterEach(() => {
    Reflect.deleteProperty(navigator, "credentials");
});

/** The backend's two passkey ceremonies; `unlocks` when the PRF output came. */
function ceremonies() {
    const sent: unknown[] = [];
    server.use(
        http.post("/api/session/passkeys/options", async ({ request }) => {
            sent.push(await request.json());
            return HttpResponse.json({
                publicKey: {
                    rp: { id: "ratchet.corp.example", name: "Ratchet UI" },
                    user: { id: "AQI", name: "ana.ruiz", displayName: "Ana Ruiz" },
                    challenge: "AwQ",
                    pubKeyCredParams: [{ type: "public-key", alg: -7 }],
                    extensions: { credProps: true, prf: {} },
                },
            });
        }),
        http.post("/api/session/passkeys", async ({ request }) => {
            sent.push(await request.json());
            return HttpResponse.json({
                id: 7,
                publicKey: { challenge: "BQY", extensions: { prf: { eval: { first: "BwgJ" } } } },
            });
        }),
        http.post("/api/session/passkeys/7/prf", async ({ request }) => {
            const body = (await request.json()) as { prf: string | null };
            sent.push(body);
            passkeys = body.prf === null ? 0 : 1;
            return HttpResponse.json(
                {
                    id: 7,
                    label: "Added during setup",
                    createdAt: "2026-12-08T10:00:00Z",
                    lastUsedAt: null,
                    backupEligible: false,
                    backedUp: false,
                    transports: ["internal"],
                    unlocks: body.prf !== null,
                },
                { status: 201 },
            );
        }),
    );
    return sent;
}

describe("the unlock step", () => {
    it("adds a passkey that unlocks, its PRF output apart from the credential", async () => {
        const user = userEvent.setup();
        const sent = ceremonies();
        browser.create.mockResolvedValue(credential("create", bytes(9)));
        browser.get.mockResolvedValue(credential("get", bytes(9, 9)));
        renderApp("/setup/unlock");

        const add = await screen.findByRole("button", { name: "Add a passkey" });
        expect(screen.getByRole("button", { name: "Finish setup" })).toBeDisabled();
        await user.click(add);

        expect(await screen.findByText("Added")).toBeVisible();
        expect(screen.getByRole("button", { name: "Finish setup" })).toBeEnabled();
        expect(sent[0]).toEqual({ label: "Added during setup" });
        expect(sent[1]).toMatchObject({ prf: null, credential: { id: "AQID" } });
        expect(sent[2]).toMatchObject({ prf: "CQk", credential: { clientExtensionResults: {} } });
        const salt = (browser.get.mock.calls[0]?.[0] as CredentialRequestOptions).publicKey
            ?.extensions?.prf?.eval?.first as Uint8Array;
        expect(Array.from(salt)).toEqual([7, 8, 9]);
    });

    it("says when the passkey cannot unlock", async () => {
        const user = userEvent.setup();
        ceremonies();
        browser.create.mockResolvedValue(credential("create", null));
        browser.get.mockResolvedValue(credential("get", null));
        renderApp("/setup/unlock");

        await user.click(await screen.findByRole("button", { name: "Add a passkey" }));

        expect(await screen.findByText("This passkey only signs in")).toBeVisible();
        expect(screen.getByRole("button", { name: "Finish setup" })).toBeDisabled();
    });

    it("names the certificate when Chromium refuses for it", async () => {
        const user = userEvent.setup();
        ceremonies();
        browser.create.mockRejectedValue(
            new DOMException(
                "WebAuthn is not supported on sites with TLS certificate errors.",
                "NotAllowedError",
            ),
        );
        renderApp("/setup/unlock");

        await user.click(await screen.findByRole("button", { name: "Add a passkey" }));

        expect(await screen.findByText("Passkeys cannot work here")).toBeVisible();
        expect(screen.getByText("Not added")).toBeVisible();
        expect(screen.getByRole("button", { name: "Add a passkey" })).toBeVisible();
    });

    it("shows any other refusal as the browser's", async () => {
        const user = userEvent.setup();
        ceremonies();
        browser.create.mockRejectedValue(new DOMException("Canceled", "NotAllowedError"));
        renderApp("/setup/unlock");

        await user.click(await screen.findByRole("button", { name: "Add a passkey" }));

        expect(await screen.findByText("The browser refused the passkey")).toBeVisible();
    });

    it("warns ahead when the certificate is self-signed", async () => {
        warnings = ["selfSigned"];
        renderApp("/setup/unlock");

        expect(await screen.findByText("Passkeys may not work")).toBeVisible();
        expect(screen.getByText(/certificate is self-signed/)).toBeVisible();
    });

    it("checks the passphrase, sets it, then finishes on the Clusters page", async () => {
        const user = userEvent.setup();
        server.use(
            http.put("/api/session/passphrase", async ({ request }) => {
                const body = (await request.json()) as { passphrase: string };

                if (body.passphrase === "correct horse battery") {
                    return problem({
                        status: 400,
                        title: "Bad Request",
                        reason: "invalid",
                        detail: "the passphrase must not be your sign-in password",
                    });
                }

                passphrase = true;
                return new HttpResponse(null, { status: 204 });
            }),
            http.post("/api/setup/finish", () => {
                finished = true;
                return HttpResponse.json({ ...setupStatus(8), mode: "cluster" });
            }),
        );
        const router = renderApp("/setup/unlock");

        await user.type(await screen.findByLabelText("Passphrase"), "too short");
        await user.type(screen.getByLabelText("Confirm passphrase"), "too short");
        await user.click(screen.getByRole("button", { name: "Set passphrase" }));
        expect(await screen.findByText(/at least 12 characters/)).toBeVisible();

        await user.clear(screen.getByLabelText("Passphrase"));
        await user.clear(screen.getByLabelText("Confirm passphrase"));
        await user.type(screen.getByLabelText("Passphrase"), "correct horse battery");
        await user.type(screen.getByLabelText("Confirm passphrase"), "correct horse battery");
        await user.click(screen.getByRole("button", { name: "Set passphrase" }));
        expect(await screen.findByText(/must not be your sign-in password/)).toBeVisible();

        await user.clear(screen.getByLabelText("Passphrase"));
        await user.clear(screen.getByLabelText("Confirm passphrase"));
        await user.type(screen.getByLabelText("Passphrase"), "a long passphrase of mine");
        await user.type(screen.getByLabelText("Confirm passphrase"), "a long passphrase of mine");
        await user.click(screen.getByRole("button", { name: "Set passphrase" }));

        expect(await screen.findByText("Set")).toBeVisible();
        await user.click(screen.getByRole("button", { name: "Finish setup" }));

        expect(await screen.findByRole("heading", { name: "Clusters" })).toBeVisible();
        expect(router.state.location.pathname).toBe("/clusters");
    });
});
