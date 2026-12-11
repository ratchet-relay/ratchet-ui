import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { beforeEach, describe, expect, it } from "vitest";
import { problem, server } from "../test/server";
import { renderApp, setupStatus } from "../test/setupApp";
import type { SetupStatus } from "./screens";

/** The fake backend's setup state: the first `done` steps are done. */
let done = 0;

function status(): SetupStatus {
    return setupStatus(done);
}

const ENVIRONMENT = {
    configFile: "/etc/ratchet-ui/ratchet-ui.yml",
    publicUrl: "https://ratchet.corp.example",
    port: 8443,
    https: true,
    certificate: {
        subject: "CN=ratchet.corp.example",
        names: ["ratchet.corp.example", "10.0.8.20"],
        issuer: "CN=ratchet.corp.example",
        notBefore: "2026-12-01T12:00:00Z",
        notAfter: "2027-12-01T12:00:00Z",
        selfSigned: true,
        warnings: ["selfSigned"],
    },
    database: { product: "PostgreSQL", version: "16.4", database: "ratchet_ui", user: "ratchet" },
    masterKeyId: "3fa94c1e0b7d22a1",
};

beforeEach(() => {
    done = 0;
    server.use(http.get("/api/setup", () => HttpResponse.json(status())));
});

describe("the setup wizard", () => {
    it("starts a fresh install at Requirements, Start waiting for the box", async () => {
        const user = userEvent.setup();
        const router = renderApp("/");

        expect(await screen.findByRole("heading", { name: "Before you start" })).toBeVisible();
        expect(screen.getByText("Step 1 of 10")).toBeVisible();
        const steps = screen.getByRole("navigation", { name: "Setup steps" });
        expect(within(steps).getAllByRole("listitem")).toHaveLength(10);
        expect(within(steps).getByText("Requirements").closest("li")).toHaveAttribute(
            "aria-current",
            "step",
        );
        const start = screen.getByRole("button", { name: "Start" });
        expect(start).toBeDisabled();
        expect(screen.getByText("Check the box to start.")).toBeVisible();

        await user.click(screen.getByRole("checkbox", { name: "I have these ready" }));
        await user.click(start);

        expect(await screen.findByRole("heading", { name: "Setup token" })).toBeVisible();
        expect(router.state.location.pathname).toBe("/setup/token");
    });

    it("opens setup with the token, then shows the environment", async () => {
        const user = userEvent.setup();
        let sent: unknown = null;
        server.use(
            http.post("/api/setup/session", async ({ request }) => {
                sent = await request.json();
                done = 1;
                return new HttpResponse(null, { status: 204 });
            }),
            http.get("/api/setup/environment", () => HttpResponse.json(ENVIRONMENT)),
        );
        renderApp("/setup/token");

        await user.type(await screen.findByRole("textbox", { name: "Setup token" }), "7qk2-mx9h");
        await user.click(screen.getByRole("button", { name: "Continue" }));

        expect(await screen.findByRole("heading", { name: "Environment" })).toBeVisible();
        expect(sent).toEqual({ token: "7qk2-mx9h" });
        expect(await screen.findByText("Self-signed")).toBeVisible();
        expect(screen.getByText("This certificate is self-signed")).toBeVisible();
        expect(screen.getByText("PostgreSQL 16.4")).toBeVisible();
        expect(screen.getByText("Dec 1, 2026 to Dec 1, 2027")).toBeVisible();
    });

    it("says a wrong token is wrong, and too many tries are too many", async () => {
        const user = userEvent.setup();
        let tries = 0;
        server.use(
            http.post("/api/setup/session", () => {
                tries += 1;
                return tries === 1
                    ? problem({ status: 401, title: "Unauthorized", reason: "invalid" })
                    : problem({ status: 429, title: "Too Many Requests", reason: "limited" });
            }),
        );
        renderApp("/setup/token");
        const field = await screen.findByRole("textbox", { name: "Setup token" });

        await user.type(field, "wrong");
        await user.click(screen.getByRole("button", { name: "Continue" }));

        expect(
            await screen.findByText("The setup token is wrong. It is in the server log."),
        ).toBeVisible();
        expect(field).toHaveAttribute("aria-invalid", "true");

        await user.click(screen.getByRole("button", { name: "Continue" }));

        expect(await screen.findByRole("alert")).toHaveTextContent("Too many tries");
    });

    it("asks for the token again when this browser has no setup session", async () => {
        done = 1;
        server.use(
            http.get("/api/setup/environment", () =>
                problem({ status: 401, title: "Unauthorized", reason: "notSignedIn" }),
            ),
        );
        const router = renderApp("/setup/environment");

        expect(await screen.findByText("Open setup again")).toBeVisible();
        expect(router.state.location.pathname).toBe("/setup/token");
        expect(screen.getByRole("textbox", { name: "Setup token" })).toBeVisible();
    });

    it("binds the master key once a copy is confirmed", async () => {
        const user = userEvent.setup();
        done = 1;
        let sent: unknown = null;
        server.use(
            http.get("/api/setup/master-key", () =>
                HttpResponse.json({ bound: false, keyId: "3fa94c1e0b7d22a1", warning: "Keep it." }),
            ),
            http.put("/api/setup/master-key", async ({ request }) => {
                sent = await request.json();
                done = 2;
                return HttpResponse.json(status());
            }),
            // The authentication step it goes on to.
            http.get("/api/setup/environment", () =>
                HttpResponse.json({
                    configFile: "/etc/ratchet-ui/ratchet-ui.yml",
                    publicUrl: "https://ratchet.corp.example",
                    port: 8443,
                    https: true,
                    certificate: null,
                    database: null,
                    masterKeyId: "3fa94c1e0b7d22a1",
                }),
            ),
            http.get("/api/setup/login-methods", () => HttpResponse.json([])),
            http.get("/api/setup/authentication", () =>
                HttpResponse.json({
                    allowedDomains: [],
                    localEmailVerification: false,
                    localAccounts: false,
                    sources: { allowedDomains: "builtIn", localEmailVerification: "builtIn" },
                    defaults: { allowedDomains: [], localEmailVerification: false },
                }),
            ),
        );
        const router = renderApp("/setup/master-key");

        expect(await screen.findByText("Keep it.")).toBeVisible();
        const next = screen.getByRole("button", { name: "Continue" });
        expect(next).toBeDisabled();

        await user.click(
            screen.getByRole("checkbox", { name: "I keep a copy of this key outside this host" }),
        );
        await user.click(next);

        expect(await screen.findByRole("heading", { name: "Authentication" })).toBeVisible();
        expect(sent).toEqual({ keyStored: true });
        expect(router.state.location.pathname).toBe("/setup/authentication");
    });

    it("says why the master key cannot be bound", async () => {
        const user = userEvent.setup();
        done = 1;
        server.use(
            http.get("/api/setup/master-key", () =>
                HttpResponse.json({ bound: false, keyId: "3fa94c1e0b7d22a1", warning: "Keep it." }),
            ),
            http.put("/api/setup/master-key", () =>
                problem({
                    status: 409,
                    title: "Conflict",
                    detail: "the master key is not 32 bytes of base64",
                    reason: "outOfOrder",
                }),
            ),
        );
        renderApp("/setup/master-key");

        await user.click(
            await screen.findByRole("checkbox", {
                name: "I keep a copy of this key outside this host",
            }),
        );
        await user.click(screen.getByRole("button", { name: "Continue" }));

        expect(await screen.findByRole("alert")).toHaveTextContent(
            "the master key is not 32 bytes of base64. Fix the variable the config file names and restart.",
        );
    });

    it("shows only the configuration problem while the database cannot be used", async () => {
        server.use(
            http.get("/api/setup", () =>
                HttpResponse.json({ ...status(), blocked: "databaseAuthFailed" }),
            ),
        );
        renderApp("/setup/token");

        expect(
            await screen.findByRole("heading", { name: "The database refused the sign-in" }),
        ).toBeVisible();
        expect(screen.getByText("The app keeps trying to connect.")).toBeVisible();
        expect(screen.getByRole("button", { name: "Reload" })).toBeVisible();
        expect(screen.queryByRole("navigation")).toBeNull();
    });
});
