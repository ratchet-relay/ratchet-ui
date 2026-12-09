import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { beforeEach, describe, expect, it } from "vitest";
import { server } from "../../test/server";
import { renderApp, setupStatus } from "../../test/setupApp";

/** The fake backend's recovery setting. */
let clear: boolean | null = null;

beforeEach(() => {
    clear = null;
    server.use(
        http.get("/api/setup", () => HttpResponse.json(setupStatus(clear === null ? 6 : 7))),
        http.get("/api/setup/recovery", () =>
            HttpResponse.json({ clearAdminsByDefault: clear, source: "builtIn", default: null }),
        ),
        http.put("/api/setup/recovery", async ({ request }) => {
            clear = ((await request.json()) as { clearAdminsByDefault: boolean })
                .clearAdminsByDefault;
            return HttpResponse.json({
                clearAdminsByDefault: clear,
                source: "admin",
                default: null,
            });
        }),
        http.get("/api/session", () =>
            HttpResponse.json({ unlock: { unlocked: true, passkeys: 0, passphrase: false } }),
        ),
        http.get("/api/setup/environment", () => HttpResponse.json({ certificate: null })),
    );
});

describe("the recovery step", () => {
    it("starts unchecked, as recommended, and saves it on Continue", async () => {
        const user = userEvent.setup();
        const router = renderApp("/setup/recovery");

        expect(await screen.findByRole("radio", { name: /Not checked/ })).toBeChecked();
        expect(screen.getByText(/Every recovery is audited/)).toBeVisible();
        await user.click(screen.getByRole("button", { name: "Continue" }));

        expect(await screen.findByRole("heading", { name: "Unlock" })).toBeVisible();
        expect(clear).toBe(false);
        expect(router.state.location.pathname).toBe("/setup/unlock");
    });

    it("saves checked when picked", async () => {
        const user = userEvent.setup();
        renderApp("/setup/recovery");

        await user.click(await screen.findByRole("radio", { name: /^Checked/ }));
        await user.click(screen.getByRole("button", { name: "Continue" }));

        expect(await screen.findByRole("heading", { name: "Unlock" })).toBeVisible();
        expect(clear).toBe(true);
    });
});
