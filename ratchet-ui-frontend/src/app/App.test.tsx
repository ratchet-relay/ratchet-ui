import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { afterEach, describe, expect, it } from "vitest";
import type { Session } from "../session/boot";
import { item, rights } from "../test/clusters";
import { session } from "../test/fixtures";
import { resetThemeChoice, THEME_KEY } from "../theme/themeChoice";
import { problem, server } from "../test/server";
import { renderApp } from "../test/setupApp";

/** The sign-in page's methods: local accounts only. */
const METHODS = {
    methods: [],
    localSignIn: true,
    localRegistration: false,
    passwordReset: false,
    passkeySignIn: false,
    emailRequired: true,
    registration: null,
};

/**
 * The backend after setup (or, in mode `cluster`, before the first cluster): this session, or
 * none (with the sign-in page's methods), and no clusters.
 */
function signedIn(user: Session | null, mode: "done" | "cluster" = "done"): void {
    server.use(
        http.get("/api/setup", () => HttpResponse.json({ mode, steps: [], next: null })),
        http.get("/api/recovery", () => HttpResponse.json({ running: false })),
        http.get("/api/clusters", () => HttpResponse.json([])),
        http.get("/api/auth/methods", () => HttpResponse.json(METHODS)),
        http.get("/api/session", () =>
            user === null
                ? problem({ status: 401, title: "Unauthorized", reason: "notSignedIn" })
                : HttpResponse.json(user),
        ),
    );
}

/** The whole app at an address, as `main.tsx` builds it (with a memory history). */
const app = renderApp;

afterEach(() => {
    window.localStorage.clear();
    delete document.documentElement.dataset.theme;
    resetThemeChoice();
});

describe("the app", () => {
    it("sends a signed-out visitor to sign-in, keeping the address", async () => {
        signedIn(null);

        const router = app("/c/1/topics");

        expect(await screen.findByRole("heading", { name: "Sign in" })).toBeInTheDocument();
        expect(router.state.location.search).toBe("?next=%2Fc%2F1%2Ftopics");
    });

    it("shows the cluster section on a cluster's pages, the current one marked", async () => {
        signedIn(session());
        server.use(
            http.get("/api/clusters", () =>
                HttpResponse.json([
                    item(1, "prod-eu", {
                        certificate: {
                            spiffeId: "spiffe://example.org/user/ada",
                            notAfter: "2027-03-14T12:00:00Z",
                            expired: false,
                        },
                    }),
                ]),
            ),
            http.get("/api/clusters/1/me", () => HttpResponse.json(rights())),
            http.get("/api/clusters/1/topics", () => HttpResponse.json({ topics: [] })),
        );

        app("/c/1/topics");

        const nav = await screen.findByRole("navigation", { name: "Main" });
        expect(
            within(nav).getByRole("heading", { name: "Cluster management" }),
        ).toBeInTheDocument();
        expect(within(nav).getByRole("link", { name: "Topics" })).toHaveAttribute(
            "aria-current",
            "page",
        );
        expect(within(nav).getByRole("link", { name: "Overview" })).not.toHaveAttribute(
            "aria-current",
        );
        expect(
            await screen.findByRole("heading", { level: 1, name: "Topics" }),
        ).toBeInTheDocument();
    });

    it("leaves the cluster section out until a cluster is chosen, and Admin out for a non-admin", async () => {
        signedIn(session());

        app("/clusters");

        const nav = await screen.findByRole("navigation", { name: "Main" });
        expect(within(nav).getByRole("link", { name: "Clusters" })).toBeInTheDocument();
        expect(within(nav).queryByRole("link", { name: "Account" })).toBeNull();
        expect(within(nav).queryByRole("heading", { name: "Cluster management" })).toBeNull();
        expect(within(nav).queryByRole("heading", { name: "Admin" })).toBeNull();
    });

    it("shows the Admin section to a UI admin", async () => {
        signedIn(session({ admin: true }));

        app("/");

        const nav = await screen.findByRole("navigation", { name: "Main" });
        expect(within(nav).getByRole("heading", { name: "Admin" })).toBeInTheDocument();
        expect(within(nav).getByRole("link", { name: "Audit log" })).toBeInTheDocument();
        expect(within(nav).getByText("System")).toBeInTheDocument();
    });

    it("marks the group that holds the current page", async () => {
        signedIn(session());

        app("/c/1/nodes");

        const nav = await screen.findByRole("navigation", { name: "Main" });
        expect(within(nav).getByRole("link", { name: "Nodes" })).toHaveAttribute(
            "aria-current",
            "page",
        );
        expect(within(nav).getByText("Infrastructure").closest("details")).toHaveAttribute("open");
    });

    it("sends the first account to the Clusters page to add the first cluster", async () => {
        signedIn(session({ canAddCluster: true }), "cluster");

        const router = app("/");

        expect(
            await screen.findByRole("heading", { name: "Connect to your first cluster" }),
        ).toBeInTheDocument();
        expect(router.state.location.pathname).toBe("/clusters");
        expect(screen.getByRole("status")).toHaveTextContent("Setup is not finished");
        expect(screen.getAllByRole("link", { name: "Connect to a new cluster" })).toHaveLength(2);
        expect(screen.getByText("No clusters yet")).toBeInTheDocument();
        expect(screen.getByText("First account")).toBeInTheDocument();
    });

    it("tells everyone else that no cluster exists yet", async () => {
        signedIn(session(), "cluster");

        app("/clusters");

        expect(await screen.findByRole("heading", { name: "No clusters yet" })).toBeInTheDocument();
        expect(screen.queryByRole("link", { name: "Connect to a new cluster" })).toBeNull();
        expect(screen.queryByRole("status")).toBeNull();
        expect(screen.getByText("Member")).toBeInTheDocument();
    });

    it("pins the theme from the user menu and remembers it", async () => {
        signedIn(session());
        const user = userEvent.setup();
        app("/clusters");

        await user.click(await screen.findByRole("button", { name: /Ada Admin/ }));
        expect(screen.getByRole("menuitemradio", { name: /System/ })).toHaveAttribute(
            "aria-checked",
            "true",
        );
        await user.click(screen.getByRole("menuitemradio", { name: "Dark" }));

        expect(document.documentElement.dataset.theme).toBe("dark");
        expect(window.localStorage.getItem(THEME_KEY)).toBe("dark");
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
            http.get("/api/clusters", () => HttpResponse.json([])),
            http.get("/api/auth/methods", () => HttpResponse.json(METHODS)),
        );
        const user = userEvent.setup();
        app("/clusters");

        await user.click(await screen.findByRole("button", { name: /Ada Admin/ }));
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
