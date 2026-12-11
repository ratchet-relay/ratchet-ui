import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { Session } from "../session/boot";
import type { Passkey } from "../session/passkeys";
import { session } from "../test/fixtures";
import { problem, server } from "../test/server";
import { renderApp } from "../test/setupApp";

/** The backend after setup, signed in as `state.user`, with its passkeys and no clusters. */
function backend(user: Session, passkeys: Passkey[] = []) {
    const state = { user, passkeys };
    server.use(
        http.get("/api/setup", () => HttpResponse.json({ mode: "done", steps: [], next: null })),
        http.get("/api/recovery", () => HttpResponse.json({ running: false })),
        http.get("/api/session", () => HttpResponse.json(state.user)),
        http.get("/api/clusters", () => HttpResponse.json([])),
        http.get("/api/session/passkeys", () => HttpResponse.json(state.passkeys)),
    );
    return state;
}

function passkey(id: number, label: string, unlocks = true): Passkey {
    return {
        id,
        label,
        createdAt: "2026-03-14T10:00:00Z",
        lastUsedAt: null,
        backupEligible: true,
        backedUp: true,
        transports: ["internal"],
        unlocks,
    };
}

const STRONG = "Str0ng!pass";

describe("the account page", () => {
    it("keeps each tab in the address, and knows no other", async () => {
        backend(session());
        const user = userEvent.setup();
        const router = renderApp("/account");

        expect(await screen.findByRole("heading", { name: "Profile" })).toBeVisible();
        await user.click(screen.getByRole("tab", { name: "Sign-in and unlock" }));
        expect(router.state.location.pathname).toBe("/account/sign-in");
        expect(await screen.findByRole("heading", { name: "Sign-in methods" })).toBeVisible();
        await user.click(screen.getByRole("tab", { name: "Profile" }));
        expect(router.state.location.pathname).toBe("/account");

        await router.navigate("/account/profile");
        expect(await screen.findByRole("heading", { name: "Page not found" })).toBeVisible();
    });

    it("shows a provider account's address, with no password or address change", async () => {
        backend(
            session({
                localEmail: null,
                email: "ana@corp.example",
                emailVerified: true,
                methods: [{ slug: "corp", kind: "oidc", name: "Corp SSO" }],
            }),
        );
        renderApp("/account");

        expect(await screen.findByText("ana@corp.example")).toBeVisible();
        expect(screen.getByText("Confirmed")).toBeVisible();
        expect(screen.getByText("Your sign-in provider sets it.")).toBeVisible();
        expect(screen.queryByLabelText("New address")).toBeNull();
        expect(screen.queryByRole("heading", { name: "Password" })).toBeNull();
    });
});

describe("the profile tab", () => {
    it("asks for another address with the current password, then shows it waiting", async () => {
        const state = backend(session());
        server.use(
            http.put("/api/session/email", async ({ request }) => {
                const body = (await request.json()) as { email: string; currentPassword: string };

                if (body.currentPassword !== STRONG) {
                    return problem({
                        status: 401,
                        title: "Unauthorized",
                        reason: "wrongCredentials",
                    });
                }

                state.user = { ...state.user, pendingEmail: body.email };
                return HttpResponse.json({ pendingEmail: body.email }, { status: 202 });
            }),
        );
        const user = userEvent.setup();
        renderApp("/account");
        const email = await screen.findByRole("region", { name: "Email" });
        const send = within(email).getByRole("button", { name: "Send confirmation link" });

        await user.type(within(email).getByLabelText("New address"), "ada@new.example");
        await user.click(send);
        expect(await within(email).findByText("Fill in your current password.")).toBeVisible();
        await user.type(within(email).getByLabelText("Current password"), "wrong");
        await user.click(send);
        expect(await within(email).findByText("The current password is wrong.")).toBeVisible();

        await user.clear(within(email).getByLabelText("Current password"));
        await user.type(within(email).getByLabelText("Current password"), STRONG);
        await user.click(send);

        expect(await within(email).findByText("Waiting for confirmation")).toBeVisible();
        expect(within(email).getByText("ada@new.example")).toBeVisible();
        expect(within(email).getByLabelText("New address")).toHaveValue("");
    });

    it("changes the password", async () => {
        backend(session());
        let sent: unknown = null;
        server.use(
            http.put("/api/session/password", async ({ request }) => {
                sent = await request.json();
                return new HttpResponse(null, { status: 204 });
            }),
        );
        const user = userEvent.setup();
        renderApp("/account");
        const password = await screen.findByRole("region", { name: "Password" });

        await user.type(within(password).getByLabelText("Current password"), "Old-pass1!");
        await user.type(within(password).getByLabelText("New password"), STRONG);
        await user.type(within(password).getByLabelText("Confirm new password"), STRONG);
        await user.click(within(password).getByRole("button", { name: "Change password" }));

        expect(await screen.findByText("Password changed")).toBeVisible();
        expect(sent).toEqual({ currentPassword: "Old-pass1!", newPassword: STRONG });
    });
});

describe("passkeys", () => {
    const browser = { create: vi.fn(), get: vi.fn() };

    beforeEach(() => {
        browser.create.mockReset();
        browser.get.mockReset();
        Object.defineProperty(navigator, "credentials", { value: browser, configurable: true });
    });

    afterEach(() => {
        Reflect.deleteProperty(navigator, "credentials");
    });

    it("renames one from its row menu", async () => {
        const state = backend(session(), [passkey(1, "Work laptop")]);
        server.use(
            http.patch("/api/session/passkeys/1", async ({ request }) => {
                const body = (await request.json()) as { label: string };
                state.passkeys = [passkey(1, body.label)];
                return HttpResponse.json(state.passkeys[0]);
            }),
        );
        const user = userEvent.setup();
        renderApp("/account/sign-in");

        await user.click(await screen.findByRole("button", { name: "Actions for Work laptop" }));
        await user.click(await screen.findByRole("menuitem", { name: "Rename" }));
        const dialog = await screen.findByRole("dialog", { name: 'Rename passkey "Work laptop"' });
        const name = within(dialog).getByLabelText("Name");
        expect(name).toHaveFocus();
        await user.clear(name);
        await user.type(name, "  Desk laptop {Enter}");

        expect(await screen.findByRole("cell", { name: "Desk laptop" })).toBeVisible();
        expect(screen.queryByRole("dialog")).toBeNull();
    });

    it("says why the last way to unlock cannot be removed", async () => {
        backend(session(), [passkey(1, "Work laptop")]);
        server.use(
            http.delete("/api/session/passkeys/1", () =>
                problem({ status: 409, title: "Conflict", reason: "lastUnlockMethod" }),
            ),
        );
        const user = userEvent.setup();
        renderApp("/account/sign-in");

        await user.click(await screen.findByRole("button", { name: "Actions for Work laptop" }));
        await user.click(await screen.findByRole("menuitem", { name: "Remove" }));
        const dialog = await screen.findByRole("alertdialog");
        expect(dialog).toHaveAccessibleDescription("It is your only way to unlock your keys.");
        await user.click(within(dialog).getByRole("button", { name: "Remove passkey" }));

        expect(await within(dialog).findByText("It is your last way to unlock")).toBeVisible();
    });

    it("adds one that only signs in, and says so until closed", async () => {
        const state = backend(
            session({ unlock: { unlocked: true, passkeys: 0, passphrase: true } }),
        );
        const added = passkey(2, "Phone", false);
        server.use(
            http.post("/api/session/passkeys/options", () =>
                HttpResponse.json({ publicKey: creation() }),
            ),
            http.post("/api/session/passkeys", () =>
                HttpResponse.json({ id: 2, publicKey: { challenge: "AQID", rpId: "localhost" } }),
            ),
            http.post("/api/session/passkeys/2/prf", () => {
                state.passkeys = [added];
                return HttpResponse.json(added, { status: 201 });
            }),
        );
        browser.create.mockResolvedValue(credential("create"));
        browser.get.mockResolvedValue(credential("get"));
        const user = userEvent.setup();
        renderApp("/account/sign-in");

        await user.click(await screen.findByRole("button", { name: "Add passkey" }));
        const dialog = await screen.findByRole("dialog", { name: "Add passkey" });
        await user.click(within(dialog).getByRole("button", { name: "Add passkey" }));
        expect(within(dialog).getByText("Give the passkey a name.")).toBeVisible();
        await user.type(within(dialog).getByLabelText("Name"), "Phone{Enter}");

        expect(await within(dialog).findByText("This passkey only signs in")).toBeVisible();
        await user.click(within(dialog).getByRole("button", { name: "Done" }));
        expect(screen.queryByRole("dialog")).toBeNull();
        expect(await screen.findByRole("cell", { name: "Phone" })).toBeVisible();
    });

    it("tells a ceremony the browser refused", async () => {
        backend(session(), [passkey(1, "Work laptop")]);
        server.use(
            http.post("/api/session/passkeys/options", () =>
                HttpResponse.json({ publicKey: creation() }),
            ),
        );
        browser.create.mockRejectedValue(new DOMException("canceled", "NotAllowedError"));
        const user = userEvent.setup();
        renderApp("/account/sign-in");

        await user.click(await screen.findByRole("button", { name: "Add passkey" }));
        const dialog = await screen.findByRole("dialog", { name: "Add passkey" });
        await user.type(within(dialog).getByLabelText("Name"), "Phone{Enter}");

        expect(await within(dialog).findByText("The browser refused the passkey")).toBeVisible();
    });
});

describe("the passphrase", () => {
    it("checks a new one before sending it", async () => {
        backend(session({ unlock: { unlocked: true, passkeys: 1, passphrase: false } }));
        const user = userEvent.setup();
        renderApp("/account/sign-in");

        expect(await screen.findByText(/^Not set\./)).toBeVisible();
        await user.click(screen.getByRole("button", { name: "Set passphrase" }));
        const dialog = await screen.findByRole("dialog", { name: "Set passphrase" });
        await user.type(within(dialog).getByLabelText("New passphrase"), "short");
        await user.click(within(dialog).getByRole("button", { name: "Set passphrase" }));
        expect(await within(dialog).findByText(/at least 12 characters/)).toBeVisible();

        await user.type(within(dialog).getByLabelText("New passphrase"), " but now long");
        await user.type(within(dialog).getByLabelText("Confirm passphrase"), "other");
        await user.click(within(dialog).getByRole("button", { name: "Set passphrase" }));
        expect(await within(dialog).findByText("The two passphrases do not match.")).toBeVisible();
    });

    it("changes it in a locked session once unlocked: the change waits for the unlock", async () => {
        const locked = { unlocked: false, passkeys: 0, passphrase: true };
        const state = backend(session({ unlock: locked }));
        const sent: string[] = [];
        server.use(
            http.put("/api/session/passphrase", async ({ request }) => {
                if (!state.user.unlock.unlocked) {
                    return problem({
                        status: 423,
                        title: "Locked",
                        reason: "locked",
                        unlockWith: ["passphrase"],
                    });
                }

                sent.push(((await request.json()) as { passphrase: string }).passphrase);
                return new HttpResponse(null, { status: 204 });
            }),
            http.post("/api/session/unlock", () => {
                state.user = { ...state.user, unlock: { ...locked, unlocked: true } };
                return HttpResponse.json(state.user.unlock);
            }),
        );
        const user = userEvent.setup();
        renderApp("/account/sign-in");

        await user.click(await screen.findByRole("button", { name: "Change passphrase" }));
        const change = await screen.findByRole("dialog", { name: "Change passphrase" });
        await user.type(within(change).getByLabelText("New passphrase"), "a new passphrase");
        await user.type(within(change).getByLabelText("Confirm passphrase"), "a new passphrase");
        await user.click(within(change).getByRole("button", { name: "Change passphrase" }));

        const unlock = await screen.findByRole("dialog", { name: "Unlock your session" });
        await user.type(within(unlock).getByLabelText("Passphrase"), "the old one{Enter}");

        expect(await screen.findByText("Passphrase changed")).toBeVisible();
        expect(sent).toEqual(["a new passphrase"]);
        expect(screen.queryByRole("dialog")).toBeNull();
        expect(screen.getByRole("button", { name: "Lock session" })).toBeVisible();
    });
});

describe("the activity tab", () => {
    it("pages through the user's events, naming the clusters it knows", async () => {
        backend(session());
        const asked: (string | null)[] = [];
        server.use(
            http.get("/api/clusters", () =>
                HttpResponse.json([{ id: 1, name: "prod-eu", mode: "b", state: "active" }]),
            ),
            http.get("/api/session/audit", ({ request }) => {
                const before = new URL(request.url).searchParams.get("before");
                asked.push(before);
                const event = (id: number, clusterId: number | null) => ({
                    id,
                    at: "2026-12-01T09:02:00Z",
                    action: "topic.alter",
                    clusterId,
                    target: `target-${String(id)}`,
                    outcome: id === 1 ? "failed" : "ok",
                    details: {},
                });
                return HttpResponse.json(
                    before === null
                        ? { items: [event(3, 1), event(2, 9)], next: 2 }
                        : { items: [event(1, null)], next: null },
                );
            }),
        );
        const user = userEvent.setup();
        renderApp("/account/activity");

        expect(await screen.findByRole("cell", { name: "prod-eu" })).toBeVisible();
        expect(screen.getByRole("cell", { name: "Cluster 9" })).toBeVisible();
        await user.click(screen.getByRole("button", { name: "Load more" }));

        expect(await screen.findByRole("cell", { name: "target-1" })).toBeVisible();
        expect(screen.getByText("Failed")).toBeVisible();
        expect(screen.getByText("All 3 shown")).toBeVisible();
        expect(asked).toEqual([null, "2"]);
    });
});

/** Creation options as the backend sends them (binary values as base64url). */
function creation() {
    return {
        challenge: "AQID",
        rp: { id: "localhost", name: "Ratchet UI" },
        user: { id: "AQID", name: "ada@example.com", displayName: "Ada Admin" },
        pubKeyCredParams: [{ type: "public-key", alg: -7 }],
        extensions: { credProps: true, prf: {} },
    };
}

function bytes(...values: number[]): ArrayBuffer {
    return new Uint8Array(values).buffer;
}

/** What the browser gives for a passkey without PRF. */
function credential(kind: "create" | "get") {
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
        getClientExtensionResults: () => (kind === "create" ? { prf: { enabled: false } } : {}),
    };
}
