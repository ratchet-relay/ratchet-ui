import { QueryClientProvider } from "@tanstack/react-query";
import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { createMemoryRouter, RouterProvider } from "react-router";
import { describe, expect, it } from "vitest";
import type { Session } from "../session/boot";
import { session } from "../test/fixtures";
import { problem, server } from "../test/server";
import { createQueryClient } from "./queryClient";
import { routes } from "./routes";

/** The backend after setup: with this session, or none. */
function signedIn(user: Session | null): void {
    server.use(
        http.get("/api/setup", () => HttpResponse.json({ mode: "done", steps: [], next: null })),
        http.get("/api/recovery", () => HttpResponse.json({ running: false })),
        http.get("/api/session", () =>
            user === null
                ? problem({ status: 401, title: "Unauthorized", reason: "notSignedIn" })
                : HttpResponse.json(user),
        ),
    );
}

/** The whole app at an address, as `main.tsx` builds it (with a memory history). */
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

describe("the app", () => {
    it("sends a signed-out visitor to sign-in, keeping the address", async () => {
        signedIn(null);

        const router = app("/c/1/topics");

        expect(await screen.findByRole("heading", { name: "Sign in" })).toBeInTheDocument();
        expect(router.state.location.search).toBe("?next=%2Fc%2F1%2Ftopics");
    });

    it("shows the cluster section on a cluster's pages, the current one marked", async () => {
        signedIn(session());

        app("/c/1/topics");

        const nav = await screen.findByRole("navigation", { name: "Main" });
        expect(within(nav).getByRole("heading", { name: "Cluster" })).toBeInTheDocument();
        expect(within(nav).getByRole("link", { name: "Topics" })).toHaveAttribute(
            "aria-current",
            "page",
        );
        expect(within(nav).getByRole("link", { name: "Overview" })).not.toHaveAttribute(
            "aria-current",
        );
        expect(screen.getByRole("heading", { level: 1, name: "Topics" })).toBeInTheDocument();
    });

    it("leaves the cluster section out elsewhere, and Admin out for a non-admin", async () => {
        signedIn(session());

        app("/clusters");

        const nav = await screen.findByRole("navigation", { name: "Main" });
        expect(within(nav).getByRole("link", { name: "Clusters" })).toBeInTheDocument();
        expect(within(nav).queryByRole("heading", { name: "Cluster" })).toBeNull();
        expect(within(nav).queryByRole("heading", { name: "Admin" })).toBeNull();
    });

    it("shows the Admin section to a UI admin", async () => {
        signedIn(session({ admin: true }));

        app("/");

        const nav = await screen.findByRole("navigation", { name: "Main" });
        expect(within(nav).getByRole("heading", { name: "Admin" })).toBeInTheDocument();
        expect(within(nav).getByRole("link", { name: "Audit" })).toBeInTheDocument();
    });

    it("shows not found for an unknown address", async () => {
        signedIn(session());

        app("/no/such/page");

        expect(await screen.findByRole("heading", { name: "Page not found" })).toBeInTheDocument();
    });

    it("signs out from the user menu and goes to sign-in", async () => {
        let current: Session | null = session();
        server.use(
            http.get("/api/setup", () =>
                HttpResponse.json({ mode: "done", steps: [], next: null }),
            ),
            http.get("/api/recovery", () => HttpResponse.json({ running: false })),
            http.get("/api/session", () =>
                current === null
                    ? problem({ status: 401, title: "Unauthorized", reason: "notSignedIn" })
                    : HttpResponse.json(current),
            ),
            http.post("/api/session/logout", () => {
                current = null;
                return new HttpResponse(null, { status: 204 });
            }),
        );
        const user = userEvent.setup();
        app("/clusters");

        await user.click(await screen.findByRole("button", { name: "Ada Admin" }));
        await user.click(await screen.findByRole("menuitem", { name: "Sign out" }));

        expect(await screen.findByRole("heading", { name: "Sign in" })).toBeInTheDocument();
    });

    it("says so when the backend cannot be reached", async () => {
        server.use(http.get("/api/setup", () => HttpResponse.error()));

        app("/");

        expect(
            await screen.findByRole("heading", { name: "Ratchet UI cannot start" }),
        ).toBeInTheDocument();
        expect(screen.getByText("The server cannot be reached.")).toBeInTheDocument();
    });
});
