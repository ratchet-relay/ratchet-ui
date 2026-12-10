import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { backend, detail, item, noRights, PRINCIPAL, rights } from "../test/clusters";
import { session } from "../test/fixtures";
import { problem, server } from "../test/server";
import { renderApp } from "../test/setupApp";
import type { ClusterHealth, Group, Me, NodeInfo } from "./queries";

const CONNECTED = {
    certificate: { spiffeId: PRINCIPAL, notAfter: "2027-03-14T12:00:00Z", expired: false },
};

function node(id: number, change: Partial<NodeInfo> = {}): NodeInfo {
    return {
        id,
        address: `10.0.4.1${String(id)}:7480`,
        voting: true,
        readOnly: false,
        answering: true,
        health: "OK",
        healthReportAgeMs: 2000,
        ...change,
    };
}

function group(name: string, change: Partial<Group> = {}): Group {
    return {
        name,
        cluster: false,
        default: false,
        degraded: false,
        hostedByAnsweringNode: true,
        leader: 1,
        voters: [1, 2, 3],
        learners: [],
        members: [1, 2, 3],
        tagFilters: [],
        topicCount: 9,
        transferRunning: false,
        txlogBytes: 640 * 1024 * 1024,
        zoneFilter: null,
        ...change,
    };
}

const NODES = [node(1), node(2), node(3, { health: "DEGRADED", healthReportAgeMs: 12000 })];
const HEALTH: ClusterHealth = { worst: "DEGRADED", nodes: NODES };

/**
 * prod-eu, connected, answering `/me` with `answer` (with `refreshed` when asked to read them
 * again); counts the `/me` calls.
 */
function connected(answer: Me, refreshed: Me = answer) {
    const user = session();
    const state = backend(user, [item(1, "prod-eu", CONNECTED)]);
    state.details[1] = detail(1, "prod-eu", { nodes: ["10.0.4.11:7480"] });
    const calls = { me: 0, refreshed: 0 };
    server.use(
        http.get("/api/clusters/1/me", ({ request }) => {
            calls.me += 1;

            if (new URL(request.url).searchParams.get("refresh") === "true") {
                calls.refreshed += 1;
                return HttpResponse.json(refreshed);
            }

            return HttpResponse.json(answer);
        }),
    );
    return calls;
}

function card(name: string) {
    return within(screen.getByRole("region", { name }));
}

async function findCard(name: string) {
    return within(await screen.findByRole("region", { name }));
}

/** The table row holding `text`. */
function rowOf(scope: ReturnType<typeof card>, text: string) {
    const found = scope.getByText(text).closest("tr");

    if (found === null) {
        throw new Error(`no row for ${text}`);
    }

    return within(found);
}

describe("a cluster's overview", () => {
    it("shows an admin the health, the nodes, the groups and their own rights", async () => {
        connected(rights());
        server.use(
            http.get("/api/clusters/1/health", () => HttpResponse.json(HEALTH)),
            http.get("/api/clusters/1/groups", () =>
                HttpResponse.json({
                    groups: [
                        group("default", { default: true, topicCount: 28 }),
                        group("telemetry", {
                            degraded: true,
                            tagFilters: ["ssd"],
                            voters: [1, 2, 99],
                        }),
                    ],
                }),
            ),
        );
        renderApp("/c/1");

        expect(await screen.findByRole("heading", { name: "Overview" })).toBeVisible();
        const nodes = await findCard("Nodes");
        expect(await nodes.findByText("2 of 3 nodes OK")).toBeVisible();
        expect(nodes.getByText("10.0.4.11:7480")).toBeVisible();
        // Node 1's address is one the UI dials: a seed.
        expect(await rowOf(nodes, "10.0.4.11:7480").findByText("Seed")).toBeVisible();
        expect(rowOf(nodes, "10.0.4.12:7480").queryByText("Seed")).toBeNull();
        expect(rowOf(nodes, "10.0.4.13:7480").getByText("12 s")).toBeVisible();
        const groups = await findCard("Groups");
        expect(await groups.findByText("telemetry")).toBeVisible();
        expect(groups.getByText("tag ssd")).toBeVisible();
        // Nodes go by address; one the node list does not hold, by its id.
        expect(rowOf(groups, "telemetry").getAllByText("10.0.4.11:7480")).toHaveLength(2);
        expect(rowOf(groups, "telemetry").getByText("Node 99")).toBeVisible();
        expect(rowOf(groups, "telemetry").getByText("640 MB")).toBeVisible();
        const yours = card("Your rights");
        expect(yours.getByText(PRINCIPAL)).toBeVisible();
        expect(yours.getByText("Admin on *: full rights on this cluster")).toBeVisible();
        expect(yours.getByText(/ACL table version 87/)).toBeVisible();
        const access = card("Your access to prod-eu");
        expect(access.getByText("Valid until Mar 14, 2027")).toBeVisible();
        expect(access.getByText("Admin on *")).toBeVisible();
        expect(access.getByRole("link", { name: "Your certificate" })).toHaveAttribute(
            "href",
            "/clusters/1/certificate",
        );
    });

    it("leaves the sections a certificate may not read empty, with a quiet line, and calls nothing", async () => {
        // No health or groups handler: a call would fail the test.
        connected(noRights());
        renderApp("/c/1");

        expect(await screen.findByText("Your certificate cannot read nodes here.")).toBeVisible();
        expect(screen.getByText("Your certificate cannot read data groups here.")).toBeVisible();
        expect(card("Your rights").getByText("None name you")).toBeVisible();
        expect(
            card("Your access to prod-eu").getByText("Your certificate has no rights here"),
        ).toBeVisible();
        expect(screen.queryByRole("alert")).toBeNull();
    });

    it("reads the rights again from the access box", async () => {
        const calls = connected(noRights(), rights({ admin: false }));
        renderApp("/c/1");
        const user = userEvent.setup();

        expect(
            await (
                await findCard("Your access to prod-eu")
            ).findByText("Your certificate has no rights here"),
        ).toBeVisible();
        await user.click(
            card("Your access to prod-eu").getByRole("button", { name: "Read your rights again" }),
        );

        expect(
            await card("Your access to prod-eu").findByText("Monitor · Topics: *"),
        ).toBeVisible();
        expect(calls.refreshed).toBe(1);
        expect(calls.me).toBe(2);
    });
});

describe("a cluster without a usable certificate", () => {
    it("offers Connect and calls nothing on the cluster", async () => {
        backend(session(), [item(3, "payments-eu")]);
        renderApp("/c/3");

        expect(
            await screen.findByRole("heading", { name: "You're not connected to payments-eu" }),
        ).toBeVisible();
        expect(screen.getByRole("link", { name: "Connect" })).toHaveAttribute(
            "href",
            "/clusters/3/certificate",
        );
        expect(card("Your access to payments-eu").getByText("Not connected")).toBeVisible();
    });

    it("offers Replace when the certificate expired", async () => {
        backend(session(), [
            item(2, "staging", {
                certificate: { spiffeId: "s", notAfter: "2026-12-01T12:00:00Z", expired: true },
            }),
        ]);
        renderApp("/c/2/nodes");

        expect(
            await screen.findByRole("heading", {
                name: "Your certificate for staging expired Dec 1, 2026",
            }),
        ).toBeVisible();
        expect(screen.getByRole("link", { name: "Replace" })).toHaveAttribute(
            "href",
            "/clusters/2/certificate",
        );
    });

    it("offers Replace when the cluster says the certificate expired since the list was read", async () => {
        backend(session(), [item(1, "prod-eu", CONNECTED)]);
        server.use(
            http.get("/api/clusters/1/me", () =>
                problem({
                    status: 409,
                    title: "Certificate expired",
                    reason: "certificateExpired",
                    notAfter: "2026-12-09T12:00:00Z",
                }),
            ),
        );
        renderApp("/c/1");

        expect(
            await screen.findByRole("heading", {
                name: "Your certificate for prod-eu expired Dec 9, 2026",
            }),
        ).toBeVisible();
    });

    it("says a pending cluster is still being set up", async () => {
        backend(session(), [item(5, "analytics-dr", { mode: "issued", state: "pending" })]);
        renderApp("/c/5");

        expect(
            await screen.findByRole("heading", { name: "analytics-dr is still being set up" }),
        ).toBeVisible();
        expect(screen.getByRole("link", { name: "Open its page" })).toHaveAttribute(
            "href",
            "/clusters/5",
        );
    });
});

describe("the infrastructure pages", () => {
    it("opens why a node is not OK, asked of that node", async () => {
        connected(rights());
        server.use(
            http.get("/api/clusters/1/nodes", () => HttpResponse.json({ nodes: NODES })),
            http.get("/api/clusters/1/nodes/3/health", () =>
                HttpResponse.json({
                    state: "DEGRADED",
                    reasons: ["EXTENSION_MISSING"],
                    unknownReasonBits: 0,
                }),
            ),
        );
        const user = userEvent.setup();
        renderApp("/c/1/nodes");

        expect(await screen.findByText("3 voting · 0 read-only")).toBeVisible();
        await user.click(screen.getByRole("button", { name: "Why" }));
        const dialog = within(await screen.findByRole("dialog", { name: "10.0.4.13:7480 health" }));

        expect(
            await dialog.findByText("An extension a topic enables is not loaded on this node."),
        ).toBeVisible();
    });

    it("shows a failed read with Try again", async () => {
        connected(rights());
        let answers = 0;
        server.use(
            http.get("/api/clusters/1/nodes", () => {
                answers += 1;
                return answers === 1
                    ? problem({
                          status: 502,
                          title: "Cluster unreachable",
                          reason: "connectionFailed",
                      })
                    : HttpResponse.json({ nodes: NODES });
            }),
        );
        const user = userEvent.setup();
        renderApp("/c/1/nodes");

        expect(await screen.findByRole("alert")).toHaveTextContent("Cluster unreachable");
        await user.click(screen.getByRole("button", { name: "Try again" }));

        expect(await screen.findByText("10.0.4.13:7480")).toBeVisible();
    });

    it("turns a denial into the quiet line and reads the rights again when they changed", async () => {
        const calls = connected(rights());
        server.use(
            http.get("/api/clusters/1/groups", () =>
                problem({
                    status: 403,
                    title: "Denied",
                    reason: "denied",
                    rightsChanged: true,
                }),
            ),
        );
        renderApp("/c/1/groups");

        expect(
            await screen.findByText("Your certificate cannot read data groups here."),
        ).toBeVisible();
        await screen.findByRole("heading", { name: "Groups" });
        await expect.poll(() => calls.me).toBe(2);
    });

    it("shows the cluster settings, read only", async () => {
        connected(rights());
        server.use(
            http.get("/api/clusters/1/settings", () =>
                HttpResponse.json({
                    maxFrameBytes: 4 * 1024 * 1024,
                    maxInflightAppends: 1024,
                    minVoters: 3,
                    maxGroups: 16,
                }),
            ),
        );
        renderApp("/c/1/settings");

        expect(
            await screen.findByText("4 MB: the largest message any topic may allow"),
        ).toBeVisible();
        expect(screen.getByText("1,024 per partition leader")).toBeVisible();
        expect(screen.queryByRole("button", { name: "Save" })).toBeNull();
    });
});

describe("the first page", () => {
    it("opens the overview of the user's first usable cluster", async () => {
        const state = backend(session(), [
            item(2, "staging", {
                certificate: { spiffeId: "s", notAfter: "2026-12-01T12:00:00Z", expired: true },
            }),
            item(1, "prod-eu", CONNECTED),
            item(3, "payments-eu"),
        ]);
        state.details[1] = detail(1, "prod-eu");
        server.use(http.get("/api/clusters/1/me", () => HttpResponse.json(noRights())));
        const router = renderApp("/");

        expect(await screen.findByRole("heading", { name: "Overview" })).toBeVisible();
        expect(router.state.location.pathname).toBe("/c/1");
    });
});
