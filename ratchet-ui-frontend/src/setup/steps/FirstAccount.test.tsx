import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { problem, server } from "../../test/server";
import { renderApp, setupStatus } from "../../test/setupApp";

/** Whether the fake backend has the first account, and its local sign-in. */
let made = false;
let localSignIn = true;

const GOOGLE = {
    slug: "google",
    kind: "oidc",
    name: "Google",
    logo: "google",
    signInUrl: "/oauth2/authorization/google",
};

function session() {
    return {
        id: 1,
        name: "Ana Ruiz",
        email: "ana@corp.example",
        emailVerified: true,
        state: "active",
        localEmail: "ana@corp.example",
        methods: [],
        setup: true,
        mustChangePassword: false,
        mustConfirmEmail: false,
        admin: false,
        canAddCluster: false,
        pendingEmail: null,
        unlock: { unlocked: false, methods: [] },
    };
}

beforeEach(() => {
    made = false;
    localSignIn = true;
    server.use(
        http.get("/api/setup", () =>
            HttpResponse.json(setupStatus(4, made ? { firstAccount: "done" } : {})),
        ),
        http.get("/api/auth/methods", () =>
            HttpResponse.json({
                methods: [GOOGLE],
                localSignIn,
                localRegistration: false,
                passwordReset: localSignIn,
                passkeySignIn: false,
                emailRequired: true,
                registration: null,
            }),
        ),
        http.get("/api/session", () =>
            made
                ? HttpResponse.json(session())
                : problem({ status: 401, title: "Unauthorized", reason: "notSignedIn" }),
        ),
    );
});

afterEach(() => {
    window.history.replaceState(null, "", "/");
});

/** Fills the local account form. */
async function fill(
    user: ReturnType<typeof userEvent.setup>,
    password: string,
    again: string = password,
) {
    await user.type(await screen.findByLabelText("Email"), "ana@corp.example");
    await user.type(screen.getByLabelText("Password"), password);
    await user.type(screen.getByLabelText("Confirm password"), again);
}

describe("the first account step", () => {
    it("offers each provider and the local form", async () => {
        renderApp("/setup/first-account");

        const google = await screen.findByRole("link", { name: "Sign in with Google" });
        expect(google).toHaveAttribute("href", "/oauth2/authorization/google");
        expect(screen.getByText("or create a local account")).toBeVisible();
        expect(screen.getByRole("button", { name: "Continue" })).toBeDisabled();
        expect(screen.getByText("Create the account or sign in to continue.")).toBeVisible();
    });

    it("leaves out the local form while local accounts are off", async () => {
        localSignIn = false;
        renderApp("/setup/first-account");

        expect(await screen.findByRole("link", { name: "Sign in with Google" })).toBeVisible();
        expect(screen.queryByRole("button", { name: "Create account" })).toBeNull();
    });

    it("checks the form in order before sending it", async () => {
        const user = userEvent.setup();
        renderApp("/setup/first-account");

        await user.click(await screen.findByRole("button", { name: "Create account" }));
        expect(await screen.findByRole("alert")).toHaveTextContent(
            "Fill in the email and both passwords.",
        );

        await fill(user, "Short1!");
        await user.click(screen.getByRole("button", { name: "Create account" }));
        expect(screen.getByRole("alert")).toHaveTextContent("8 to 64 characters");

        await user.clear(screen.getByLabelText("Password"));
        await user.type(screen.getByLabelText("Password"), "nouppercase1!");
        await user.click(screen.getByRole("button", { name: "Create account" }));
        expect(screen.getByRole("alert")).toHaveTextContent("an upper case letter");

        await user.clear(screen.getByLabelText("Password"));
        await user.type(screen.getByLabelText("Password"), "Long-Password-2");
        await user.click(screen.getByRole("button", { name: "Create account" }));
        expect(screen.getByRole("alert")).toHaveTextContent("The passwords do not match.");
    });

    it("creates the local account, then goes on", async () => {
        const user = userEvent.setup();
        server.use(
            http.post("/api/setup/first-account", async ({ request }) => {
                expect(await request.json()).toEqual({
                    email: "ana@corp.example",
                    password: "Long-Password-1",
                    name: null,
                });
                made = true;
                return HttpResponse.json(setupStatus(5), { status: 201 });
            }),
            // The registration step it goes on to.
            http.get("/api/setup/registration", () =>
                HttpResponse.json({ mode: null, source: "builtIn", default: null }),
            ),
        );
        const router = renderApp("/setup/first-account");

        await fill(user, "Long-Password-1");
        await user.click(screen.getByRole("button", { name: "Create account" }));

        expect(await screen.findByText("Signed in as Ana Ruiz")).toBeVisible();
        expect(screen.getByText(/ana@corp\.example\. You finish setup/)).toBeVisible();
        expect(screen.queryByRole("button", { name: "Create account" })).toBeNull();
        await user.click(screen.getByRole("button", { name: "Continue" }));
        expect(router.state.location.pathname).toBe("/setup/registration");
        expect(await screen.findByRole("heading", { name: "Registration" })).toBeVisible();
    });

    it("says why a provider sign-in came back refused", async () => {
        window.history.replaceState(null, "", "/?signin=refused&reason=domain");
        renderApp("/setup/first-account");

        expect(await screen.findByRole("alert")).toHaveTextContent(
            "Your email address's domain is not among the allowed domains.",
        );
        expect(window.location.search).toBe("");
    });
});
