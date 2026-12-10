import { QueryClientProvider } from "@tanstack/react-query";
import { cleanup, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterEach, describe, expect, it } from "vitest";
import { createQueryClient } from "../app/queryClient";
import { routes } from "../app/routes";
import type { Session } from "../session/boot";
import { session } from "../test/fixtures";
import { problem, server } from "../test/server";

/** The backend after setup, its session changed by what a test does. */
function backend(start: Session | null) {
    const state = { user: start };
    server.use(
        http.get("/api/setup", () => HttpResponse.json({ mode: "done", steps: [], next: null })),
        http.get("/api/recovery", () => HttpResponse.json({ running: false })),
        http.get("/api/session", () =>
            state.user === null
                ? problem({ status: 401, title: "Unauthorized", reason: "notSignedIn" })
                : HttpResponse.json(state.user),
        ),
        http.get("/api/auth/methods", () =>
            HttpResponse.json({
                methods: [
                    {
                        slug: "corp",
                        kind: "oidc",
                        name: "Corp SSO",
                        logo: "oidc",
                        signInUrl: "/oauth2/authorization/corp",
                    },
                    { slug: "local", kind: "local", name: "Email and password", signInUrl: null },
                ],
                localSignIn: true,
                localRegistration: true,
                registration: "approval",
                passwordReset: true,
                emailRequired: true,
                passkeySignIn: false,
            }),
        ),
    );
    return state;
}

function app(path: string) {
    const queryClient = createQueryClient(() => undefined);
    const router = createMemoryRouter(routes(queryClient), { initialEntries: [path] });
    render(
        <QueryClientProvider client={queryClient}>
            <RouterProvider router={router} />
        </QueryClientProvider>,
    );
    return router;
}

const STRONG = "Str0ng!pass";

afterEach(() => {
    sessionStorage.clear();
});

describe("sign-in", () => {
    it("says a wrong password, then signs in and goes on to next", async () => {
        const state = backend(null);
        server.use(
            http.post("/api/auth/login", async ({ request }) => {
                const body = (await request.json()) as { email: string; password: string };

                if (body.password !== STRONG) {
                    return problem({
                        status: 401,
                        title: "Unauthorized",
                        reason: "wrongCredentials",
                    });
                }

                state.user = session();
                return HttpResponse.json(state.user);
            }),
        );
        const user = userEvent.setup();
        const router = app("/account");

        await user.type(await screen.findByLabelText("Email"), "ada@example.com");
        await user.type(screen.getByLabelText("Password"), "wrong");
        await user.click(screen.getByRole("button", { name: "Sign in" }));
        expect(await screen.findByText("The email or password is wrong.")).toBeInTheDocument();

        await user.clear(screen.getByLabelText("Password"));
        await user.type(screen.getByLabelText("Password"), STRONG);
        await user.click(screen.getByRole("button", { name: "Sign in" }));
        expect(await screen.findByRole("heading", { name: "Account" })).toBeInTheDocument();
        expect(router.state.location.pathname).toBe("/account");
    });

    it("offers the provider, keeping next for its return, and the other pages", async () => {
        backend(null);
        const user = userEvent.setup();
        app("/account");
        const provider = await screen.findByRole("link", { name: "Sign in with Corp SSO" });
        // The browser would leave for the provider; jsdom cannot.
        const stay = (event: Event) => {
            event.preventDefault();
        };
        document.addEventListener("click", stay);

        await user.click(provider);
        document.removeEventListener("click", stay);

        expect(sessionStorage.getItem("ratchet.next")).toBe("/account");
        expect(screen.getByRole("link", { name: "Forgot password?" })).toBeInTheDocument();
        expect(screen.getByText(/an admin approves it/)).toBeInTheDocument();
    });

    it("goes where a provider sign-in was to go once back, then forgets it", async () => {
        backend(session());
        sessionStorage.setItem("ratchet.next", "/account");

        const router = app("/");

        expect(await screen.findByRole("heading", { name: "Account" })).toBeInTheDocument();
        expect(router.state.location.pathname).toBe("/account");
        expect(sessionStorage.getItem("ratchet.next")).toBeNull();
    });
});

describe("a provider sign-in waiting for approval", () => {
    it("keeps where it was going until the account can use the app", async () => {
        const state = backend(session({ state: "pending" }));
        sessionStorage.setItem("ratchet.next", "/account");
        app("/");
        expect(
            await screen.findByRole("heading", { name: "Waiting for approval" }),
        ).toBeInTheDocument();
        expect(sessionStorage.getItem("ratchet.next")).toBe("/account");
        cleanup();
        state.user = session();

        const router = app("/limited");

        expect(await screen.findByRole("heading", { name: "Account" })).toBeInTheDocument();
        expect(router.state.location.pathname).toBe("/account");
        expect(sessionStorage.getItem("ratchet.next")).toBeNull();
    });
});

describe("registration", () => {
    it("checks the form, then shows the confirmation the account waits for", async () => {
        const state = backend(null);
        server.use(
            http.post("/api/auth/register", () => {
                state.user = session({
                    email: null,
                    emailVerified: false,
                    state: "pending",
                    localEmail: "dana@example.com",
                    pendingEmail: "dana@example.com",
                    mustConfirmEmail: true,
                });
                return HttpResponse.json(state.user, { status: 201 });
            }),
            http.post("/api/session/email/resend", () =>
                problem({ status: 429, title: "Too Many Requests", reason: "limited" }),
            ),
        );
        const user = userEvent.setup();
        const router = app("/register");

        await user.type(await screen.findByLabelText("Email"), "dana@example.com");
        await user.type(screen.getByLabelText("Password"), STRONG);
        await user.type(screen.getByLabelText("Confirm password"), "Other!pass1");
        await user.click(screen.getByRole("button", { name: "Create account" }));
        expect(await screen.findByText("The passwords do not match.")).toBeInTheDocument();

        await user.clear(screen.getByLabelText("Confirm password"));
        await user.type(screen.getByLabelText("Confirm password"), STRONG);
        await user.click(screen.getByRole("button", { name: "Create account" }));

        expect(
            await screen.findByRole("heading", { name: "Check your email" }),
        ).toBeInTheDocument();
        expect(router.state.location.pathname).toBe("/limited");
        expect(screen.getByText(/an admin approves your account/)).toBeInTheDocument();
        await user.click(screen.getByRole("button", { name: "Send the link again" }));
        expect(await screen.findByText(/at most once a minute and five a day/)).toBeInTheDocument();
    });
});

describe("the mail links", () => {
    it("reads the reset token, takes it out of the address, and sets the password", async () => {
        backend(null);
        let sent: unknown = null;
        server.use(
            http.post("/api/auth/password-reset/confirm", async ({ request }) => {
                sent = await request.json();
                return new HttpResponse(null, { status: 204 });
            }),
        );
        const user = userEvent.setup();
        const router = app("/reset-password?token=t0k3n");

        await user.type(await screen.findByLabelText("New password"), STRONG);
        expect(router.state.location.search).toBe("");
        await user.type(screen.getByLabelText("Confirm new password"), STRONG);
        await user.click(screen.getByRole("button", { name: "Set password" }));

        expect(await screen.findByText("Password set")).toBeInTheDocument();
        expect(sent).toEqual({ token: "t0k3n", newPassword: STRONG });
    });

    it("says when a reset link has expired", async () => {
        backend(null);
        server.use(
            http.post("/api/auth/password-reset/confirm", () =>
                problem({ status: 400, title: "Bad Request", reason: "tokenInvalid" }),
            ),
        );
        const user = userEvent.setup();
        app("/reset-password?token=old");

        await user.type(await screen.findByLabelText("New password"), STRONG);
        await user.type(screen.getByLabelText("Confirm new password"), STRONG);
        await user.click(screen.getByRole("button", { name: "Set password" }));

        expect(await screen.findByText("This link has expired")).toBeInTheDocument();
        expect(screen.getByRole("link", { name: "Ask for a new one" })).toBeInTheDocument();
    });

    it("confirms an address for a session that waits for it, which then goes on", async () => {
        const state = backend(session({ mustConfirmEmail: true, emailVerified: false }));
        server.use(
            http.post("/api/auth/email/confirm", () => {
                state.user = session();
                return new HttpResponse(null, { status: 204 });
            }),
        );
        const user = userEvent.setup();
        const router = app("/confirm-email?token=t0k3n");

        await user.click(await screen.findByRole("button", { name: "Confirm address" }));

        expect(await screen.findByText("Address confirmed")).toBeInTheDocument();
        expect(router.state.location.pathname).toBe("/confirm-email");
        expect(screen.getByRole("link", { name: "Continue" })).toBeInTheDocument();
    });
});

describe("a limited session", () => {
    it("changes the password an admin set", async () => {
        const state = backend(session({ mustChangePassword: true }));
        server.use(
            http.put("/api/session/password", async ({ request }) => {
                const body = (await request.json()) as { currentPassword: string };

                if (body.currentPassword !== "Temp!pass1") {
                    return problem({
                        status: 401,
                        title: "Unauthorized",
                        reason: "wrongCredentials",
                    });
                }

                state.user = session();
                return new HttpResponse(null, { status: 204 });
            }),
        );
        const user = userEvent.setup();
        const router = app("/account");

        await user.type(await screen.findByLabelText("Current password"), "nope");
        await user.type(screen.getByLabelText("New password"), STRONG);
        await user.type(screen.getByLabelText("Confirm new password"), STRONG);
        await user.click(screen.getByRole("button", { name: "Change password" }));
        expect(await screen.findByText("The current password is wrong.")).toBeInTheDocument();

        await user.clear(screen.getByLabelText("Current password"));
        await user.type(screen.getByLabelText("Current password"), "Temp!pass1");
        await user.click(screen.getByRole("button", { name: "Change password" }));
        await screen.findByRole("navigation", { name: "Main" });
        expect(router.state.location.pathname).toBe("/");
    });

    it("waits for an admin's approval", async () => {
        backend(session({ state: "pending" }));

        app("/");

        expect(
            await screen.findByRole("heading", { name: "Waiting for approval" }),
        ).toBeInTheDocument();
        expect(screen.getByRole("button", { name: "Sign out" })).toBeInTheDocument();
    });
});

describe("forgot password", () => {
    it("asks for a link and says the same whatever the address", async () => {
        backend(null);
        server.use(
            http.post("/api/auth/password-reset", () => new HttpResponse(null, { status: 202 })),
        );
        const user = userEvent.setup();
        app("/forgot-password");

        await user.type(await screen.findByLabelText("Email"), "ada@example.com");
        await user.click(screen.getByRole("button", { name: "Send reset link" }));

        expect(await screen.findByText("Link sent")).toBeInTheDocument();
        expect(
            screen.getByText(/If you sign in with Corp SSO, reset it there/),
        ).toBeInTheDocument();
    });
});
