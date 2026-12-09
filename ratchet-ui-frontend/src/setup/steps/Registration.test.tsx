import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { beforeEach, describe, expect, it } from "vitest";
import { server } from "../../test/server";
import { renderApp, setupStatus } from "../../test/setupApp";

/** The fake backend's registration mode. */
let mode: string | null = null;

beforeEach(() => {
    mode = null;
    server.use(
        http.get("/api/setup", () => HttpResponse.json(setupStatus(mode === null ? 5 : 6))),
        http.get("/api/setup/registration", () =>
            HttpResponse.json({ mode, source: "builtIn", default: null }),
        ),
        http.put("/api/setup/registration", async ({ request }) => {
            mode = ((await request.json()) as { mode: string }).mode;
            return HttpResponse.json({ mode, source: "admin", default: null });
        }),
        http.get("/api/setup/recovery", () =>
            HttpResponse.json({ clearAdminsByDefault: null, source: "builtIn", default: null }),
        ),
    );
});

describe("the registration step", () => {
    it("starts on approval and saves the pick on Continue", async () => {
        const user = userEvent.setup();
        const router = renderApp("/setup/registration");

        expect(await screen.findByRole("radio", { name: /Approval/ })).toBeChecked();
        await user.click(screen.getByRole("radio", { name: /Open/ }));
        await user.click(screen.getByRole("button", { name: "Continue" }));

        expect(await screen.findByRole("radio", { name: /Not checked/ })).toBeVisible();
        expect(mode).toBe("open");
        expect(router.state.location.pathname).toBe("/setup/recovery");
    });

    it("shows the stored mode, and says when the config file sets it", async () => {
        mode = "open";
        server.use(
            http.get("/api/setup/registration", () =>
                HttpResponse.json({ mode, source: "property", default: "open" }),
            ),
        );
        renderApp("/setup/registration");

        expect(await screen.findByRole("radio", { name: /Open/ })).toBeChecked();
        expect(screen.getByText(/The config file sets this/)).toBeVisible();
    });
});
