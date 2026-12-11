import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import type { Session } from "../session/boot";
import { session } from "../test/fixtures";
import { problem, server } from "../test/server";
import { renderApp } from "../test/setupApp";

/** The backend after setup, signed in as this user, with no clusters; locking and unlocking work. */
function backend(user: Session): { locks: () => number } {
    let locks = 0;
    server.use(
        http.get("/api/setup", () => HttpResponse.json({ mode: "done", steps: [], next: null })),
        http.get("/api/recovery", () => HttpResponse.json({ running: false })),
        http.get("/api/session", () => HttpResponse.json(user)),
        http.get("/api/clusters", () => HttpResponse.json([])),
        http.post("/api/session/lock", () => {
            locks++;
            return new HttpResponse(null, { status: 204 });
        }),
        http.post("/api/session/unlock", () =>
            HttpResponse.json({ ...user.unlock, unlocked: true }),
        ),
    );
    return { locks: () => locks };
}

/** A user with a passphrase, the session locked or not. */
function withPassphrase(unlocked: boolean): Session {
    return session({ unlock: { unlocked, passkeys: 0, passphrase: true } });
}

describe("the shell's lock", () => {
    it("shows a session locked from the start by the top bar, which unlocks it", async () => {
        backend(withPassphrase(false));
        const user = userEvent.setup();
        renderApp("/clusters");

        await user.click(await screen.findByRole("button", { name: "Unlock session" }));
        expect(await screen.findByRole("dialog")).toHaveAccessibleDescription(
            "Your keys are locked. Unlock to use your clusters.",
        );
        await user.type(screen.getByLabelText("Passphrase"), "a passphrase{Enter}");

        expect(await screen.findByRole("button", { name: "Lock session" })).toBeVisible();
        expect(screen.queryByRole("dialog")).toBeNull();
        expect(screen.queryByRole("heading", { name: "Unlock your keys" })).toBeNull();
    });

    it("locks from the top bar, then unlocks from it", async () => {
        const { locks } = backend(withPassphrase(true));
        const user = userEvent.setup();
        renderApp("/clusters");

        await user.click(await screen.findByRole("button", { name: "Lock session" }));

        await user.click(await screen.findByRole("button", { name: "Unlock session" }));
        expect(locks()).toBe(1);
        expect(await screen.findByRole("dialog", { name: "Unlock your session" })).toBeVisible();
    });

    it("locks and unlocks from the user menu", async () => {
        const { locks } = backend(withPassphrase(true));
        const user = userEvent.setup();
        renderApp("/clusters");

        await user.click(await screen.findByRole("button", { name: /Ada Admin/ }));
        await user.click(await screen.findByRole("menuitem", { name: /^Lock session/ }));
        expect(await screen.findByRole("button", { name: "Unlock session" })).toBeVisible();
        expect(locks()).toBe(1);
        await user.click(screen.getByRole("button", { name: /Ada Admin/ }));
        await user.click(await screen.findByRole("menuitem", { name: /^Unlock session/ }));

        const dialog = await screen.findByRole("dialog", { name: "Unlock your session" });
        expect(dialog).toBeVisible();
        expect(screen.getByLabelText("Passphrase")).toHaveFocus();
    });

    it("offers no lock to a user with no way to unlock", async () => {
        backend(session({ unlock: { unlocked: false, passkeys: 0, passphrase: false } }));
        const user = userEvent.setup();
        renderApp("/clusters");

        await user.click(await screen.findByRole("button", { name: /Ada Admin/ }));

        expect(await screen.findByRole("menuitem", { name: "Account" })).toBeVisible();
        expect(screen.queryByRole("menuitem", { name: /Lock session/ })).toBeNull();
        expect(screen.queryByRole("button", { name: /Lock session|Unlock session/ })).toBeNull();
    });

    it("tells a lock that failed", async () => {
        backend(withPassphrase(true));
        server.use(
            http.post("/api/session/lock", () =>
                problem({ status: 500, title: "Internal Server Error" }),
            ),
        );
        const user = userEvent.setup();
        renderApp("/clusters");

        await user.click(await screen.findByRole("button", { name: "Lock session" }));

        expect(await screen.findByText("The session did not lock")).toBeVisible();
        expect(screen.getByRole("button", { name: "Lock session" })).toBeVisible();
    });
});
