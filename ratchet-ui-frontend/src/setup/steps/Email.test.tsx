import { screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { beforeEach, describe, expect, it } from "vitest";
import { problem, server } from "../../test/server";
import { renderApp, setupStatus } from "../../test/setupApp";

/** Whether the fake backend has local accounts on, and mail confirmed. */
let localAccounts = true;
let confirmed = false;

const SMTP = {
    enabled: null,
    host: null,
    port: null,
    security: null,
    from: null,
    userName: null,
    passwordSet: false,
    pendingTo: null,
    preset: false,
};

beforeEach(() => {
    localAccounts = true;
    confirmed = false;
    server.use(
        http.get("/api/setup", () =>
            HttpResponse.json(setupStatus(3, confirmed ? { smtp: "done" } : {})),
        ),
        http.get("/api/setup/smtp", () => HttpResponse.json(SMTP)),
        http.get("/api/setup/authentication", () =>
            HttpResponse.json({
                allowedDomains: [],
                localEmailVerification: false,
                localAccounts,
                sources: {},
                defaults: {},
            }),
        ),
    );
});

/** Fills the form as an installer would. */
async function fill(user: ReturnType<typeof userEvent.setup>) {
    await user.type(await screen.findByLabelText("Host"), "smtp.corp.example");
    await user.type(screen.getByLabelText("From"), "ratchet@corp.example");
    await user.type(screen.getByLabelText("User name"), "mailer");
    await user.type(screen.getByLabelText("Password"), "pw");
    await user.type(screen.getByLabelText("Send the test code to"), "ana@corp.example");
}

describe("the email step", () => {
    it("sends a code with the settings, then turns mail on with it", async () => {
        const user = userEvent.setup();
        server.use(
            http.put("/api/setup/smtp", async ({ request }) => {
                expect(await request.json()).toEqual({
                    enabled: true,
                    host: "smtp.corp.example",
                    port: null,
                    security: "starttls",
                    from: "ratchet@corp.example",
                    userName: "mailer",
                    password: "pw",
                    testTo: "ana@corp.example",
                });
                return HttpResponse.json(
                    { ...SMTP, pendingTo: "ana@corp.example" },
                    { status: 202 },
                );
            }),
            http.post("/api/setup/smtp/confirm", async ({ request }) => {
                const { code } = (await request.json()) as { code: string };

                if (code !== "123456") {
                    return problem({ status: 400, title: "Bad Request", reason: "codeWrong" });
                }

                confirmed = true;
                return HttpResponse.json({ ...SMTP, enabled: true });
            }),
            // The first account step it goes on to, with local accounts only.
            http.get("/api/auth/methods", () =>
                HttpResponse.json({
                    methods: [],
                    localSignIn: true,
                    localRegistration: false,
                    passwordReset: true,
                    passkeySignIn: false,
                    emailRequired: true,
                    registration: null,
                }),
            ),
        );
        const router = renderApp("/setup/email");

        expect(await screen.findByText(/Required: local accounts are on/)).toBeVisible();
        expect(screen.queryByRole("button", { name: "Skip" })).toBeNull();
        await fill(user);
        await user.click(screen.getByRole("button", { name: "Save and send code" }));
        await user.type(await screen.findByLabelText("Code"), "000000");
        await user.click(screen.getByRole("button", { name: "Confirm code" }));

        expect(await screen.findByText(/That code does not match/)).toBeVisible();
        expect(screen.getByRole("button", { name: "Continue" })).toBeDisabled();

        await user.clear(screen.getByLabelText("Code"));
        await user.type(screen.getByLabelText("Code"), "123456");
        await user.click(screen.getByRole("button", { name: "Confirm code" }));

        expect(
            await screen.findByText("The code matched. These settings are saved."),
        ).toBeVisible();
        await user.click(screen.getByRole("button", { name: "Continue" }));
        expect(router.state.location.pathname).toBe("/setup/first-account");
        expect(await screen.findByRole("heading", { name: "First account" })).toBeVisible();
    });

    it("shows the mail server's reply when it refuses", async () => {
        const user = userEvent.setup();
        server.use(
            http.put("/api/setup/smtp", () =>
                problem({
                    status: 502,
                    title: "Bad Gateway",
                    reason: "smtpFailed",
                    smtpReply: "535 5.7.8 Authentication credentials invalid",
                }),
            ),
        );
        renderApp("/setup/email");

        await fill(user);
        await user.click(screen.getByRole("button", { name: "Save and send code" }));

        expect(await screen.findByRole("alert")).toHaveTextContent(
            "The server answered: 535 5.7.8 Authentication credentials invalid",
        );
    });

    it("lets a providers-only setup skip email, which turns it off", async () => {
        const user = userEvent.setup();
        localAccounts = false;
        server.use(
            http.put("/api/setup/smtp", async ({ request }) => {
                expect(await request.json()).toEqual({ enabled: false });
                confirmed = true;
                return HttpResponse.json({ ...SMTP, enabled: false });
            }),
        );
        const router = renderApp("/setup/email");

        expect(
            await screen.findByText(/Optional: everyone signs in with a provider/),
        ).toBeVisible();
        await user.click(screen.getByRole("button", { name: "Skip" }));

        await expect.poll(() => router.state.location.pathname).toBe("/setup/first-account");
    });
});
