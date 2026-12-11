import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { beforeEach, describe, expect, it } from "vitest";
import type { components } from "../../api/schema.gen";
import { problem, server } from "../../test/server";
import { renderApp, setupStatus } from "../../test/setupApp";

type LoginMethod = components["schemas"]["LoginMethodResponse"];

/** The fake backend's login methods and allowed domains. */
let methods: LoginMethod[] = [];
let domains: string[] = [];

function local(enabled: boolean): LoginMethod {
    return {
        slug: "local",
        kind: "local",
        name: "Email and password",
        enabled,
        preset: false,
        hasClientSecret: false,
        verifiesEmail: false,
        clientId: null,
        issuer: null,
        logo: null,
        redirectUri: null,
    };
}

function authentication() {
    return {
        allowedDomains: domains,
        localEmailVerification: false,
        localAccounts: methods.some((m) => m.slug === "local" && m.enabled),
        sources: { allowedDomains: "builtIn", localEmailVerification: "builtIn" },
        defaults: { allowedDomains: [], localEmailVerification: false },
    };
}

beforeEach(() => {
    methods = [];
    domains = [];
    server.use(
        http.get("/api/setup", () => HttpResponse.json(setupStatus(2))),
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
        http.get("/api/setup/login-methods", () => HttpResponse.json(methods)),
        http.get("/api/setup/authentication", () => HttpResponse.json(authentication())),
    );
});

describe("the authentication step", () => {
    it("waits for a choice, then goes on once local accounts are on", async () => {
        const user = userEvent.setup();
        server.use(
            http.post("/api/setup/login-methods", async ({ request }) => {
                expect(await request.json()).toEqual({ kind: "local" });
                methods = [local(true)];
                return HttpResponse.json(methods[0], { status: 201 });
            }),
            // The email step it goes on to, with no mail settings yet.
            http.get("/api/setup/smtp", () =>
                HttpResponse.json({
                    enabled: null,
                    host: null,
                    port: null,
                    security: null,
                    from: null,
                    userName: null,
                    passwordSet: false,
                    pendingTo: null,
                    preset: false,
                }),
            ),
        );
        const router = renderApp("/setup/authentication");

        expect(await screen.findByText("No providers yet")).toBeVisible();
        const local_ = screen.getByRole("switch", { name: "Local accounts" });
        expect(local_).not.toBeChecked();
        expect(screen.getByRole("button", { name: "Continue" })).toBeDisabled();
        expect(screen.getByText("Add a provider or turn on local accounts.")).toBeVisible();

        await user.click(local_);

        await expect.poll(() => local_).toBeChecked();
        await user.click(screen.getByRole("button", { name: "Continue" }));
        expect(router.state.location.pathname).toBe("/setup/email");
        expect(await screen.findByRole("heading", { name: "Email" })).toBeVisible();
    });

    it("turns passkey sign-in on, which alone does not let the step go on", async () => {
        const user = userEvent.setup();
        server.use(
            http.post("/api/setup/login-methods", async ({ request }) => {
                expect(await request.json()).toEqual({ kind: "passkey" });
                methods = [{ ...local(true), slug: "passkey", kind: "passkey", name: "Passkey" }];
                return HttpResponse.json(methods[0], { status: 201 });
            }),
        );
        renderApp("/setup/authentication");
        const passkey = await screen.findByRole("switch", { name: "Passkey sign-in" });
        expect(passkey).not.toBeChecked();

        await user.click(passkey);

        await expect.poll(() => passkey).toBeChecked();
        expect(screen.getByRole("switch", { name: "Local accounts" })).not.toBeChecked();
        expect(screen.getByRole("button", { name: "Continue" })).toBeDisabled();
    });

    it("shows passkey sign-in set by the config as fixed", async () => {
        methods = [
            { ...local(true), slug: "passkey", kind: "passkey", name: "Passkey", preset: true },
        ];
        renderApp("/setup/authentication");

        const passkey = await screen.findByRole("switch", { name: "Passkey sign-in" });

        expect(passkey).toBeChecked();
        expect(passkey).toBeDisabled();
        expect(passkey).toHaveAccessibleDescription("Set by the config.");
    });

    it("turns local accounts off again, and shows a refusal", async () => {
        const user = userEvent.setup();
        methods = [local(true)];
        server.use(
            http.put("/api/setup/login-methods/local", async ({ request }) => {
                expect(await request.json()).toEqual({ enabled: false });
                return problem({
                    status: 409,
                    title: "Conflict",
                    reason: "locksYouOut",
                    detail: "this change would stop you signing in: local is your only method",
                });
            }),
        );
        renderApp("/setup/authentication");

        await user.click(await screen.findByRole("switch", { name: "Local accounts" }));

        expect(await screen.findByRole("alert")).toHaveTextContent(
            "this change would stop you signing in",
        );
    });

    it("adds a provider through the dialog and shows its redirect URI", async () => {
        const user = userEvent.setup();
        server.use(
            http.post("/api/setup/login-methods", async ({ request }) => {
                expect(await request.json()).toEqual({
                    kind: "oidc",
                    name: "Google",
                    issuer: "https://accounts.google.com",
                    clientId: "client-1",
                    clientSecret: "s3cret",
                });
                const added: LoginMethod = {
                    ...local(true),
                    slug: "google",
                    kind: "oidc",
                    name: "Google",
                    hasClientSecret: true,
                    clientId: "client-1",
                    issuer: "https://accounts.google.com",
                    logo: "google",
                    redirectUri: "https://ratchet.corp.example/login/oauth2/code/google",
                };
                methods = [added];
                return HttpResponse.json(added, { status: 201 });
            }),
            http.post("/api/setup/login-methods/google/test", () =>
                HttpResponse.json({ ok: true, problem: null, authorizationEndpoint: null }),
            ),
        );
        renderApp("/setup/authentication");

        await user.click(await screen.findByRole("button", { name: "Add provider" }));
        const dialog = await screen.findByRole("dialog", { name: "Add sign-in provider" });
        const add = within(dialog).getByRole("button", { name: "Add provider" });
        await user.click(within(dialog).getByRole("radio", { name: /OIDC provider/ }));
        expect(
            within(dialog).getByRole("link", { name: /Create the OAuth client/ }),
        ).toHaveAttribute("href", "https://support.google.com/cloud/answer/15549257");
        expect(
            within(dialog).getByRole("link", {
                name: /Add the email and xms_edov ID token claims/,
            }),
        ).toHaveAttribute(
            "href",
            "https://learn.microsoft.com/en-us/entra/identity-platform/optional-claims",
        );
        expect(within(dialog).getByText(/Its last part comes from the name/)).toBeVisible();
        expect(
            within(dialog).getByText("https://ratchet.corp.example/login/oauth2/code/", {
                exact: false,
            }),
        ).toHaveTextContent("https://ratchet.corp.example/login/oauth2/code/name");
        await user.type(within(dialog).getByLabelText("Name"), "Google");
        expect(
            within(dialog).getByText("https://ratchet.corp.example/login/oauth2/code/google"),
        ).toBeVisible();
        await user.type(within(dialog).getByLabelText("Issuer URL"), "https://accounts.google.com");
        await user.type(within(dialog).getByLabelText("Client ID"), "client-1");
        expect(add).toBeDisabled();
        await user.type(within(dialog).getByLabelText("Client secret"), "s3cret");
        await user.click(add);

        const card = await screen.findByRole("article", { name: "Google" });
        expect(screen.queryByRole("dialog")).toBeNull();
        expect(card).toHaveTextContent("https://ratchet.corp.example/login/oauth2/code/google");
        expect(screen.getByRole("button", { name: "Continue" })).toBeEnabled();

        await user.click(within(card).getByRole("button", { name: "Test" }));

        expect(await within(card).findByText("Test sign-in reached the provider")).toBeVisible();
    });

    it("adds an allowed domain in lower case, without its @", async () => {
        const user = userEvent.setup();
        server.use(
            http.put("/api/setup/authentication", async ({ request }) => {
                const body = (await request.json()) as { allowedDomains: string[] };
                domains = body.allowedDomains;
                return HttpResponse.json(authentication());
            }),
        );
        renderApp("/setup/authentication");

        await user.type(
            await screen.findByLabelText("Allowed email domains"),
            "@Corp.Example{Enter}",
        );

        expect(await screen.findByRole("button", { name: "Remove corp.example" })).toBeVisible();
        expect(domains).toEqual(["corp.example"]);
    });
});
