import { QueryClient, QueryClientProvider, useQuery } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { api, read } from "../api/client";
import { problem, server } from "../test/server";
import { askUnlock, lockState, takeUnlockState } from "./lock";
import { UnlockPrompt } from "./UnlockPrompt";

/** The answer of a call that met locked keys. */
function locked(unlockWith: string[]) {
    return problem({ status: 423, title: "Locked", reason: "locked", unlockWith });
}

/** The session's state after an unlock. */
const UNLOCKED = { unlocked: true, passkeys: 1, passphrase: true };

/** A page whose one query needs the keys: its clusters, or the problem it met. */
function Probe() {
    const clusters = useQuery({
        queryKey: ["clusters"],
        queryFn: () => read(api.GET("/api/clusters")),
        retry: false,
    });
    return (
        <>
            {clusters.isSuccess && <p>{clusters.data.length} clusters</p>}
            {clusters.isError && <p>Failed: {clusters.error.message}</p>}
            <button type="button" onClick={() => void askUnlock()}>
                Unlock
            </button>
        </>
    );
}

function show() {
    const queryClient = new QueryClient();
    render(
        <QueryClientProvider client={queryClient}>
            <Probe />
            <UnlockPrompt />
        </QueryClientProvider>,
    );
    return userEvent.setup();
}

/** `GET /api/clusters`: locked for the first `lockedFor` calls, then an empty list. */
function clusters(lockedFor: number, unlockWith = ["passphrase"]) {
    let calls = 0;
    server.use(
        http.get("/api/clusters", () =>
            ++calls <= lockedFor ? locked(unlockWith) : HttpResponse.json([]),
        ),
    );
    return () => calls;
}

const browser = { get: vi.fn() };

beforeEach(() => {
    browser.get.mockReset();
    Object.defineProperty(navigator, "credentials", { value: browser, configurable: true });
});

describe("the unlock prompt", () => {
    it("opens on a 423, says a wrong passphrase, then unlocks and runs the call again", async () => {
        const calls = clusters(1);
        const sent: unknown[] = [];
        server.use(
            http.post("/api/session/unlock", async ({ request }) => {
                const body = (await request.json()) as { passphrase: string };
                sent.push(body);
                return body.passphrase === "right passphrase"
                    ? HttpResponse.json(UNLOCKED)
                    : problem({ status: 400, title: "Bad Request", reason: "unlockFailed" });
            }),
        );
        const user = show();

        const dialog = await screen.findByRole("dialog", { name: "Unlock your session" });
        expect(dialog).toHaveAccessibleDescription(/the request that was waiting runs/);
        expect(screen.queryByRole("button", { name: "Unlock with a passkey" })).toBeNull();
        await user.type(screen.getByLabelText("Passphrase"), "wrong passphrase{Enter}");
        expect(await screen.findByText("That passphrase does not unlock your keys.")).toBeVisible();
        await user.clear(screen.getByLabelText("Passphrase"));
        await user.type(screen.getByLabelText("Passphrase"), "right passphrase{Enter}");

        expect(await screen.findByText("0 clusters")).toBeVisible();
        expect(screen.queryByRole("dialog")).toBeNull();
        expect(calls()).toBe(2);
        expect(sent).toEqual([
            { method: "passphrase", passphrase: "wrong passphrase" },
            { method: "passphrase", passphrase: "right passphrase" },
        ]);
        expect(lockState().locked).toBe(false);
    });

    it("gives the page its 423 on Cancel; an unlock later loads the page again", async () => {
        clusters(1);
        server.use(http.post("/api/session/unlock", () => HttpResponse.json(UNLOCKED)));
        const user = show();

        await screen.findByRole("dialog");
        await user.click(screen.getByRole("button", { name: "Cancel" }));
        expect(await screen.findByText("Failed: Locked")).toBeVisible();
        expect(lockState().locked).toBe(true);
        await user.click(screen.getByRole("button", { name: "Unlock" }));
        expect(await screen.findByRole("dialog")).toHaveAccessibleDescription(
            "Your keys are locked. Unlock to use your clusters.",
        );
        await user.type(screen.getByLabelText("Passphrase"), "right passphrase{Enter}");

        expect(await screen.findByText("0 clusters")).toBeVisible();
    });

    it("unlocks with a passkey: its credential and PRF output go to the backend", async () => {
        clusters(1, ["passkey"]);
        let sent: unknown = null;
        server.use(
            http.post("/api/session/unlock/options", () =>
                HttpResponse.json({ publicKey: { challenge: "AQID", rpId: "localhost" } }),
            ),
            http.post("/api/session/unlock", async ({ request }) => {
                sent = await request.json();
                return HttpResponse.json(UNLOCKED);
            }),
        );
        browser.get.mockResolvedValue(assertion());
        const user = show();

        await user.click(await screen.findByRole("button", { name: "Unlock with a passkey" }));

        expect(await screen.findByText("0 clusters")).toBeVisible();
        expect(sent).toMatchObject({ method: "passkey", credential: { id: "AQID" }, prf: "Bw" });
    });

    it("tells a passkey the browser refused", async () => {
        clusters(1, ["passkey", "passphrase"]);
        server.use(
            http.post("/api/session/unlock/options", () =>
                HttpResponse.json({ publicKey: { challenge: "AQID" } }),
            ),
        );
        browser.get.mockRejectedValue(new DOMException("canceled", "NotAllowedError"));
        const user = show();

        await user.click(await screen.findByRole("button", { name: "Unlock with a passkey" }));

        expect(await screen.findByRole("alert")).toHaveTextContent(
            "The browser refused the passkey",
        );
        expect(screen.getByRole("alert")).toHaveTextContent("Use your passphrase instead.");
    });

    it("tells too many tries", async () => {
        clusters(1);
        server.use(
            http.post("/api/session/unlock", () =>
                problem({ status: 429, title: "Too Many Requests", reason: "limited" }),
            ),
        );
        const user = show();

        await user.type(await screen.findByLabelText("Passphrase"), "a passphrase{Enter}");

        expect(await screen.findByRole("alert")).toHaveTextContent(
            "Too many triesUnlocking pauses after five failed tries.",
        );
    });

    it("opens with the session's methods when no call waits", async () => {
        server.use(http.get("/api/clusters", () => HttpResponse.json([])));
        takeUnlockState({ unlocked: false, passkeys: 2, passphrase: false });
        const user = show();
        await screen.findByText("0 clusters");

        await user.click(screen.getByRole("button", { name: "Unlock" }));

        expect(await screen.findByRole("button", { name: "Unlock with a passkey" })).toBeVisible();
        expect(screen.queryByLabelText("Passphrase")).toBeNull();
    });
});

/** A passkey's answer with a PRF output of one byte (7, base64url `Bw`). */
function assertion() {
    const bytes = (...values: number[]) => new Uint8Array(values).buffer;
    return {
        id: "AQID",
        rawId: bytes(1, 2, 3),
        type: "public-key",
        authenticatorAttachment: "platform",
        response: {
            clientDataJSON: bytes(1),
            authenticatorData: bytes(3),
            signature: bytes(4),
            userHandle: bytes(5),
        },
        getClientExtensionResults: () => ({ prf: { results: { first: bytes(7) } } }),
    };
}
