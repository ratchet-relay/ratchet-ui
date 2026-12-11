import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import {
    backend,
    CA,
    card,
    certificate,
    CONNECTED,
    connected,
    detail,
    findCard,
    item,
    KEY,
    noRights,
    pem,
    PRINCIPAL,
    rights,
    rowOf,
} from "../test/clusters";
import { session } from "../test/fixtures";
import { problem, server } from "../test/server";
import { renderApp } from "../test/setupApp";
import type { ClusterHealth, Group, NodeInfo } from "./queries";

function node(id: number, change: Partial<NodeInfo> = {}): NodeInfo {
    return {
        id,
        address: `10.0.4.1${String(id)}:7480`,
        voting: true,
        readOnly: false,
        answering: true,
        health: "ok",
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

/** The first cell of each body row in a table's card: the order shown. */
function firstColumn(scope: ReturnType<typeof card>): (string | null | undefined)[] {
    const rows = scope.getAllByRole("row").slice(1);
    return rows.map((row) => within(row).getAllByRole("cell")[0]?.textContent);
}

const NODES = [node(1), node(2), node(3, { health: "degraded", healthReportAgeMs: 12000 })];
const HEALTH: ClusterHealth = { worst: "degraded", nodes: NODES };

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
        expect(await nodes.findByText("10.0.4.11:7480")).toBeVisible();
        // The worst health first.
        expect(firstColumn(nodes)).toEqual(["10.0.4.13:7480", "10.0.4.11:7480", "10.0.4.12:7480"]);
        // Node 1's address is one the UI dials: a seed.
        expect(await rowOf(nodes, "10.0.4.11:7480").findByText("Seed")).toBeVisible();
        expect(rowOf(nodes, "10.0.4.12:7480").queryByText("Seed")).toBeNull();
        expect(rowOf(nodes, "10.0.4.13:7480").getByText("12 s")).toBeVisible();
        const groups = await findCard("Groups");
        expect(await groups.findByRole("link", { name: "telemetry" })).toHaveAttribute(
            "href",
            "/c/1/groups/telemetry",
        );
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
    it("opens a node's page from its row, where its own report says why it is not OK", async () => {
        connected(rights());
        server.use(
            http.get("/api/clusters/1/nodes", () => HttpResponse.json({ nodes: NODES })),
            http.get("/api/clusters/1/groups", () => HttpResponse.json({ groups: [] })),
            http.get("/api/clusters/1/nodes/3/health", () =>
                HttpResponse.json({
                    state: "degraded",
                    reasons: ["extensionMissing"],
                    unknownReasonBits: 0,
                }),
            ),
        );
        const user = userEvent.setup();
        renderApp("/c/1/nodes");

        expect(await screen.findByText("3 voting · 0 read-only")).toBeVisible();
        expect(screen.queryByRole("button", { name: /^Actions for/ })).toBeNull();
        await user.click(screen.getByText("10.0.4.13:7480"));

        expect(await screen.findByRole("heading", { name: "10.0.4.13:7480" })).toBeVisible();
        expect(
            await card("Health report").findByText(
                "An extension a topic enables is not loaded on this node.",
            ),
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

    it("sorts the nodes by any column, the worst health first", async () => {
        connected(rights());
        server.use(http.get("/api/clusters/1/nodes", () => HttpResponse.json({ nodes: NODES })));
        const user = userEvent.setup();
        renderApp("/c/1/nodes");
        const members = await findCard("Members");

        expect(await members.findByText("10.0.4.13:7480")).toBeVisible();
        expect(firstColumn(members)).toEqual([
            "10.0.4.11:7480",
            "10.0.4.12:7480",
            "10.0.4.13:7480",
        ]);
        await user.click(members.getByRole("button", { name: "Health" }));
        expect(firstColumn(members)[0]).toBe("10.0.4.13:7480");
        await user.click(members.getByRole("button", { name: "Answering" }));
        expect(members.getByRole("columnheader", { name: "Answering" })).toHaveAttribute(
            "aria-sort",
            "ascending",
        );
    });

    it("shows a node: what the cluster lists, its own health report and its groups", async () => {
        connected(rights());
        server.use(
            http.get("/api/clusters/1/nodes", () => HttpResponse.json({ nodes: NODES })),
            http.get("/api/clusters/1/nodes/3/health", () =>
                HttpResponse.json({
                    state: "degraded",
                    reasons: ["applyStopped"],
                    unknownReasonBits: 0,
                }),
            ),
            http.get("/api/clusters/1/groups", () =>
                HttpResponse.json({
                    groups: [
                        group("default", { default: true, leader: 3 }),
                        group("telemetry", { voters: [1, 2], learners: [3], members: [1, 2, 3] }),
                        group("audit", { voters: [1, 2], members: [1, 2] }),
                    ],
                }),
            ),
        );
        renderApp("/c/1/nodes/3");

        expect(await screen.findByRole("heading", { name: "10.0.4.13:7480" })).toBeVisible();
        const details = await findCard("Details");
        expect(details.getByText("Voting member")).toBeVisible();
        expect(details.getByText("12 s")).toBeVisible();
        expect(
            await card("Health report").findByText("The node stopped applying for an extension."),
        ).toBeVisible();
        const groups = await findCard("Groups");
        expect(await groups.findByRole("link", { name: "default" })).toHaveAttribute(
            "href",
            "/c/1/groups/default",
        );
        expect(rowOf(groups, "default").getByText("Leader")).toBeVisible();
        expect(rowOf(groups, "telemetry").getByText("Learner")).toBeVisible();
        expect(groups.queryByText("audit")).toBeNull();
    });

    it("says when the cluster lists no node with the address's ID", async () => {
        connected(rights());
        server.use(
            http.get("/api/clusters/1/nodes", () => HttpResponse.json({ nodes: NODES })),
            http.get("/api/clusters/1/groups", () => HttpResponse.json({ groups: [] })),
        );
        renderApp("/c/1/nodes/42");

        expect(await screen.findByRole("heading", { name: "No node 42" })).toBeVisible();
        expect(screen.getByRole("link", { name: "All nodes" })).toHaveAttribute(
            "href",
            "/c/1/nodes",
        );
    });

    it("shows a group: its details and its nodes, the leader first", async () => {
        connected(rights());
        server.use(
            http.get("/api/clusters/1/nodes", () => HttpResponse.json({ nodes: NODES })),
            http.get("/api/clusters/1/groups", () =>
                HttpResponse.json({
                    groups: [
                        group("telemetry", {
                            leader: 2,
                            voters: [1, 2, 99],
                            learners: [3],
                            members: [1, 2, 3, 99],
                            zoneFilter: "eu-1",
                            tagFilters: ["ssd"],
                        }),
                    ],
                }),
            ),
        );
        renderApp("/c/1/groups/telemetry");

        expect(await screen.findByRole("heading", { name: "telemetry" })).toBeVisible();
        const details = await findCard("Details");
        expect(details.getByRole("link", { name: "10.0.4.12:7480" })).toHaveAttribute(
            "href",
            "/c/1/nodes/2",
        );
        expect(details.getByRole("link", { name: "9 (show)" })).toHaveAttribute(
            "href",
            "/c/1/topics?group=telemetry",
        );
        expect(details.getByText("zone eu-1, tag ssd")).toBeVisible();
        const nodes = card("Nodes");
        expect(firstColumn(nodes)).toEqual([
            "10.0.4.12:7480",
            "10.0.4.11:7480",
            "Node 99",
            "10.0.4.13:7480",
        ]);
        expect(rowOf(nodes, "10.0.4.13:7480").getByText("Learner")).toBeVisible();
        expect(rowOf(nodes, "10.0.4.13:7480").getByText("Degraded")).toBeVisible();
        expect(rowOf(nodes, "Node 99").getAllByText("Not known")).toHaveLength(2);
        // A row opens its node, from the keyboard too.
        rowOf(nodes, "10.0.4.13:7480").getByText("Learner").closest("tr")?.focus();
        await userEvent.keyboard("{Enter}");
        expect(await screen.findByRole("heading", { name: "10.0.4.13:7480" })).toBeVisible();
    });

    it("says when the cluster lists no group by the address's name", async () => {
        connected(rights());
        server.use(
            http.get("/api/clusters/1/nodes", () => HttpResponse.json({ nodes: NODES })),
            http.get("/api/clusters/1/groups", () => HttpResponse.json({ groups: [] })),
        );
        renderApp("/c/1/groups/gone");

        expect(await screen.findByRole("heading", { name: "No group gone" })).toBeVisible();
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

describe("a replaced certificate", () => {
    it("reads the rights again with the new certificate", async () => {
        const state = backend(session(), [item(1, "prod-eu", CONNECTED)]);
        state.details[1] = detail(1, "prod-eu");
        state.certificates[1] = certificate({ spiffeId: PRINCIPAL });
        let answer = noRights();
        let calls = 0;
        server.use(
            http.get("/api/clusters/1/me", () => {
                calls += 1;
                return HttpResponse.json(answer);
            }),
            http.get("/api/clusters/1/health", () => HttpResponse.json(HEALTH)),
            http.get("/api/clusters/1/groups", () => HttpResponse.json({ groups: [] })),
            http.put("/api/clusters/:id/certificate", () => {
                answer = rights();
                return HttpResponse.json({ certificate: state.certificates[1] });
            }),
        );
        const user = userEvent.setup();
        renderApp("/c/1");

        const access = await findCard("Your access to prod-eu");
        expect(await access.findByText("Your certificate has no rights here")).toBeVisible();
        await user.click(access.getByRole("link", { name: "Your certificate" }));
        await user.upload(await screen.findByLabelText("Certificate (PEM)"), pem(CA, "new.pem"));
        await user.upload(screen.getByLabelText("Private key (PKCS#8 PEM)"), pem(KEY, "new.key"));
        await user.click(screen.getByRole("button", { name: "Upload and check" }));
        expect(await screen.findByText("Certificate replaced")).toBeVisible();
        await user.click(screen.getByRole("link", { name: "Open prod-eu" }));

        expect(await card("Your access to prod-eu").findByText("Admin on *")).toBeVisible();
        expect(calls).toBe(2);
    });
});
