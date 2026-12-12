import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { backend, item, PRINCIPAL, rights } from "../test/clusters";
import { session } from "../test/fixtures";
import { problem, server } from "../test/server";
import { renderApp } from "../test/setupApp";
import type { BannerItem } from "./banners";

/** An `adminLost` banner on prod-eu, as the backend sends it. */
function lost(change: Partial<BannerItem> = {}): BannerItem {
    return {
        kind: "adminLost",
        cause: "dropped",
        clusterId: 1,
        cluster: "prod-eu",
        principal: PRINCIPAL,
        checkedAt: "2026-12-10T23:13:00Z",
        rightsKnown: true,
        bootstrapOnly: false,
        proofHours: 24,
        ...change,
    };
}

/** Answers `GET /api/banners` with the given banners until `list` is given others. */
function banners(first: BannerItem[]) {
    const state = { list: first, reads: 0 };
    server.use(
        http.get("/api/banners", () => {
            state.reads += 1;
            return HttpResponse.json({ banners: state.list });
        }),
    );
    return state;
}

/** The banner, found by its opening words. */
async function banner(opening: string) {
    const strong = await screen.findByText(opening, { selector: "strong" });
    const found = strong.closest<HTMLElement>("[role=status]");

    if (found === null) {
        throw new Error(`no banner around "${opening}"`);
    }

    return found;
}

describe("the lost UI admin's banner", () => {
    it("tells of a dropped rule, the command that grants it again, and dismisses", async () => {
        backend(session(), [item(1, "prod-eu")]);
        const shown = banners([lost()]);
        let dismissed = 0;
        server.use(
            http.post("/api/banners/admin-lost/dismiss", () => {
                dismissed += 1;
                shown.list = [];
                return new HttpResponse(null, { status: 204 });
            }),
        );
        const user = userEvent.setup();
        renderApp("/clusters");

        const it = await banner("You're no longer a UI admin.");
        expect(it).toHaveTextContent(
            `A rights read on prod-eu (Dec 10, 2026, ${time("2026-12-10T23:13:00Z")}) found no ACL record with admin on * for ${PRINCIPAL}.`,
        );
        expect(within(it).getByText(/^rr_acl/, { selector: "code" })).toHaveTextContent(
            `rr_acl create-principal --grant='*:all' ${PRINCIPAL}`,
        );

        await user.click(within(it).getByRole("button", { name: "Dismiss" }));
        await expect.poll(() => dismissed).toBe(1);
        expect(await screen.findByText("Clusters", { selector: "h1" })).toBeVisible();
        await expect.poll(() => screen.queryByText("You're no longer a UI admin.")).toBeNull();
    });

    it("says why when the user was admin only as the server's admin_principal", async () => {
        backend(session(), [item(1, "prod-eu")]);
        banners([lost({ bootstrapOnly: true })]);
        renderApp("/clusters");

        const it = await banner("You're no longer a UI admin.");
        expect(it).toHaveTextContent(
            `found ${PRINCIPAL} admin there only as the server's admin_principal, which Ratchet UI does not count. To get it back`,
        );
    });

    it("says when the cluster would not list its ACL records", async () => {
        backend(session(), [item(1, "prod-eu")]);
        banners([lost({ rightsKnown: false })]);
        renderApp("/clusters");

        const it = await banner("You're no longer a UI admin.");
        expect(it).toHaveTextContent("was refused the list of ACL records");
        expect(within(it).queryByText(/^rr_acl/)).toBeNull();
    });

    it("renews a lapsed proof by reading the rights again, with no dismiss", async () => {
        const state = backend(session(), [item(1, "prod-eu")]);
        const shown = banners([lost({ cause: "stale", checkedAt: "2026-12-09T14:31:00Z" })]);
        let refreshed = 0;
        server.use(
            http.get("/api/clusters/1/me", ({ request }) => {
                if (new URL(request.url).searchParams.get("refresh") === "true") {
                    refreshed += 1;
                    shown.list = [];
                    state.user = session({ admin: true, canAddCluster: true });
                }

                return HttpResponse.json(rights());
            }),
        );
        const user = userEvent.setup();
        renderApp("/clusters");

        const it = await banner("Your UI admin rights lapsed.");
        expect(it).toHaveTextContent(
            `Your last proof of admin on * was read on prod-eu (Dec 9, 2026, ${time("2026-12-09T14:31:00Z")}), more than 24 hours ago.`,
        );
        expect(within(it).queryByRole("button", { name: "Dismiss" })).toBeNull();

        await user.click(within(it).getByRole("button", { name: "Read your rights again" }));
        await expect.poll(() => refreshed).toBe(1);
        await expect.poll(() => screen.queryByText("Your UI admin rights lapsed.")).toBeNull();
        expect(await screen.findByRole("link", { name: "Connect to a new cluster" })).toBeVisible();
    });

    it("says so when the rights cannot be read", async () => {
        backend(session(), [item(1, "prod-eu")]);
        banners([lost({ cause: "stale" })]);
        server.use(
            http.get("/api/clusters/1/me", () =>
                problem({
                    status: 502,
                    title: "Bad Gateway",
                    reason: "connectionFailed",
                    detail: "could not reach any node of cluster 1",
                }),
            ),
        );
        const user = userEvent.setup();
        renderApp("/clusters");

        const it = await banner("Your UI admin rights lapsed.");
        await user.click(within(it).getByRole("button", { name: "Read your rights again" }));
        expect(await screen.findByText("Could not read your rights")).toBeVisible();
        expect(screen.getByText("could not reach any node of cluster 1")).toBeVisible();
        expect(it).toBeInTheDocument();
    });

    it("shows nothing for the kinds the shell does not show yet", async () => {
        backend(session(), [item(1, "prod-eu")]);
        const shown = banners([
            { kind: "recoveryRun", runId: 4, startedAt: "2026-12-01T00:00:00Z" },
        ]);
        renderApp("/clusters");

        await expect.poll(() => shown.reads).toBeGreaterThan(0);
        expect(await screen.findByText("Clusters", { selector: "h1" })).toBeVisible();
        expect(
            screen.queryAllByRole("status").filter((s) => s.textContent.includes("recovery")),
        ).toHaveLength(0);
    });
});

/** The time of day as the page writes it, in the zone the tests run in. */
function time(iso: string): string {
    return new Intl.DateTimeFormat("en-US", { hour: "numeric", minute: "2-digit" }).format(
        new Date(iso),
    );
}
