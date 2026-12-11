import { screen, waitFor, within } from "@testing-library/react";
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
    topic,
} from "../test/clusters";
import { selectedClusterKey } from "../layout/selectedCluster";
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
        // The node the list came from: one per read.
        answering: id === 1,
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
        membersNotOpen: [],
        members: [1, 2, 3],
        tagFilters: [],
        topicCount: 9,
        transferRunning: false,
        txlogBytes: 640 * 1024 * 1024,
        zoneFilter: null,
        ...change,
    };
}

/** One column's cell of each body row in a table's card (the first by default): the order shown. */
function column(scope: ReturnType<typeof card>, at = 0): (string | null | undefined)[] {
    const rows = scope.getAllByRole("row").slice(1);
    return rows.map((row) => within(row).getAllByRole("cell")[at]?.textContent);
}

const NODES = [node(1), node(2), node(3, { health: "degraded", healthReportAgeMs: 12000 })];
const HEALTH: ClusterHealth = { worst: "degraded", nodes: NODES };

const GROUPS: Group[] = [
    group("default", { default: true, topicCount: 28, leader: 3 }),
    group("telemetry", {
        degraded: true,
        leader: 2,
        voters: [1, 2, 99],
        learners: [3],
        membersNotOpen: [3],
        members: [1, 2, 3, 99],
        zoneFilter: "eu-1",
        tagFilters: ["ssd"],
    }),
    group("audit", { voters: [1, 2], members: [1, 2] }),
];

const NO_TOPICS_LINE = "Your certificate has no rights on any topic here.";

/** Every read the cluster pages make, answered for an admin. */
function clusterReads() {
    server.use(
        http.get("/api/clusters/1/health", () => HttpResponse.json(HEALTH)),
        http.get("/api/clusters/1/nodes", () => HttpResponse.json({ nodes: NODES })),
        http.get("/api/clusters/1/groups", () => HttpResponse.json({ groups: GROUPS })),
        http.get("/api/clusters/1/settings", () =>
            HttpResponse.json({
                maxFrameBytes: 4 * 1024 * 1024,
                maxInflightAppends: 1024,
                minVoters: 2,
                maxGroups: 16,
            }),
        ),
        http.get("/api/clusters/1/topics", () =>
            HttpResponse.json({
                topics: [
                    topic("orders.eu.created", { group: "telemetry", messageCount: 120 }),
                    topic("payments.ledger", { group: "default", messageCount: 4000 }),
                ],
            }),
        ),
        http.get("/api/clusters/1/acls", () =>
            HttpResponse.json({
                version: 87,
                view: "all",
                rules: [
                    { principal: PRINCIPAL, topic: "*", actions: ["admin"] },
                    {
                        principal: "spiffe://corp.example/svc/a",
                        topic: "orders.*",
                        actions: ["consume"],
                    },
                ],
            }),
        ),
    );
}

describe("a cluster's overview", () => {
    it("shows the health and what the cluster holds, each count opening its list", async () => {
        connected(rights());
        clusterReads();
        renderApp("/c/1");

        expect(await screen.findByRole("heading", { name: "Overview" })).toBeVisible();
        const health = await findCard("Health");
        expect(await health.findByRole("link", { name: "Nodes not OK 1 of 3" })).toHaveAttribute(
            "href",
            "/c/1/nodes?health=notOk",
        );
        expect(
            await health.findByRole("link", { name: "Degraded data groups 1 of 3" }),
        ).toHaveAttribute("href", "/c/1/groups?state=degraded");
        const resources = card("Resources");
        expect(
            await resources.findByRole("link", {
                name: "Nodes 3 voting · 0 read-only · keeps at least 2 voting 3",
            }),
        ).toHaveAttribute("href", "/c/1/nodes");
        expect(await resources.findByRole("link", { name: "Groups Up to 16 3" })).toHaveAttribute(
            "href",
            "/c/1/groups",
        );
        // Warnings first, each with the list to act on it in.
        const attention = await findCard("Needs attention (5)");
        const findings = attention.getAllByRole("listitem").map((li) => li.textContent);
        expect(findings).toEqual([
            "▲Warning: 1 group is led by a node that is not OK Groups ›",
            "▲Warning: telemetry is not open on 10.0.4.13:7480 Groups ›",
            "▲Warning: audit has 2 voters; a group needs 3 to keep working if one fails Groups ›",
            "▲Warning: 1 group has voters on nodes that are not OK Nodes ›",
            "●Note: 1 topic has no ACL records of its own: only principals with rights on * can use it Topics ›",
        ]);
        // The whole row opens the list, filtered to what it found.
        expect(
            attention.getByRole("link", {
                name: "Note: 1 topic has no ACL records of its own: only principals with rights on * can use it Topics",
            }),
        ).toHaveAttribute("href", "/c/1/topics?check=noRecords");
        expect(
            attention.getByText("Checked 3 nodes, 3 groups, 2 topics and 2 ACL records."),
        ).toBeVisible();
        // Each node with the data groups it leads, one not OK marked.
        const leaders = card("Leadership");
        expect(
            leaders.getByText("Each data group has its own leader, which handles its writes."),
        ).toBeVisible();
        expect(
            leaders.getByRole("link", { name: "10.0.4.13:7480 Degraded Leads default" }),
        ).toHaveAttribute("href", "/c/1/nodes?node=3");
        expect(leaders.getByRole("link", { name: "10.0.4.11:7480 Leads audit" })).toBeVisible();
        // The messages in the topics the user sees, by group; audit has none of them.
        const data = card("Data by group");
        expect(
            data.getByRole("link", { name: /^default 4,000 messages · 1 topic · 97%/ }),
        ).toHaveAttribute("href", "/c/1/groups?group=default");
        expect(data.getByRole("link", { name: /^telemetry 120 messages · 1 topic/ })).toBeVisible();
        expect(data.queryByText("audit")).toBeNull();
        expect(
            await resources.findByRole("link", { name: "Topics That your certificate can see 2" }),
        ).toHaveAttribute("href", "/c/1/topics");
        expect(
            await resources.findByRole("link", { name: "ACL records All records 2" }),
        ).toHaveAttribute("href", "/c/1/acls");
        // The user's rights show once, in the sidebar's access box.
        expect(screen.queryByRole("region", { name: "Your rights" })).toBeNull();
        const access = card("Your access to prod-eu");
        expect(access.getByText(PRINCIPAL)).toBeVisible();
        expect(access.getByText("Valid until Mar 14, 2027")).toBeVisible();
        expect(access.getByText("Admin on *")).toBeVisible();
        expect(access.getByRole("link", { name: "Your certificate" })).toHaveAttribute(
            "href",
            "/clusters/1/certificate",
        );
        await userEvent.click(screen.getByRole("button", { name: "Create topic" }));
        expect(await screen.findByRole("dialog", { name: "Create topic" })).toBeVisible();
    });

    it("names the cluster leader apart, and lists only the nodes that lead a data group", async () => {
        connected(rights());
        clusterReads();
        const cluster = group("cluster", {
            cluster: true,
            degraded: true,
            leader: 2,
            txlogBytes: 16 * 1024 * 1024,
        });
        const data = GROUPS.map((g) => ({ ...g, leader: 1 }));
        server.use(
            http.get("/api/clusters/1/groups", () =>
                HttpResponse.json({ groups: [cluster, ...data] }),
            ),
        );
        renderApp("/c/1");

        // The cluster group's state on its own, not counted with the data groups.
        const health = await findCard("Health");
        expect(await health.findByRole("link", { name: "Cluster group Degraded" })).toHaveAttribute(
            "href",
            "/c/1/groups?group=cluster",
        );
        expect(health.getByRole("link", { name: "Degraded data groups 1 of 3" })).toBeVisible();
        const leaders = card("Leadership");
        expect(await leaders.findByRole("link", { name: "10.0.4.12:7480" })).toHaveAttribute(
            "href",
            "/c/1/nodes?node=2",
        );
        expect(leaders.getByText(/^Cluster leader:/)).toBeVisible();
        const rows = within(leaders.getByRole("list", { name: "Data groups led by node" }));
        expect(rows.getAllByRole("listitem").map((li) => li.textContent)).toEqual([
            "10.0.4.11:7480 Leads default, telemetry and audit",
        ]);
        // No topic is in the cluster group.
        const groups = card("Data by group")
            .getAllByRole("listitem")
            .map((li) => li.textContent);
        expect(groups).toHaveLength(2);
        expect(groups.some((text) => text.startsWith("cluster"))).toBe(false);
    });

    it("leaves out the data groups the answering node does not run, and says so", async () => {
        connected(rights());
        clusterReads();
        // From a node that does not run it, a group comes with no leader, members or log.
        const archive = group("archive", {
            hostedByAnsweringNode: false,
            leader: null,
            voters: [],
            members: [],
            txlogBytes: 0,
        });
        server.use(
            http.get("/api/clusters/1/groups", () =>
                HttpResponse.json({ groups: [group("default", { default: true }), archive] }),
            ),
        );
        renderApp("/c/1");

        const health = await findCard("Health");
        expect(
            await health.findByText("1 not known: the node that answered does not run it"),
        ).toBeVisible();
        expect(health.getByText("0 of 1")).toBeVisible();
        const leaders = card("Leadership");
        const left = "1 data group is left out: the node that answered does not run it.";
        expect(await leaders.findByText(left)).toBeVisible();
        expect(leaders.queryByText("No leader")).toBeNull();
        // Data by group counts topics, which every node lists: nothing is left out there.
        expect(card("Data by group").queryByText(left)).toBeNull();
        const attention = within(screen.getByRole("region", { name: /^Needs attention/ }));
        expect(attention.queryByText(/no leader/)).toBeNull();
        expect(
            attention.getByText(
                "Leaders and voters of 1 group: the node that answered does not run it.",
                { exact: false },
            ),
        ).toBeVisible();
    });

    it("splits the visible topics' messages by group, saying where a 0 may not stand", async () => {
        connected(rights());
        clusterReads();
        // audit runs on nodes 1 and 2 only: a node 3 that answered would list its topics with 0.
        server.use(
            http.get("/api/clusters/1/topics", () =>
                HttpResponse.json({
                    topics: [
                        topic("payments.ledger", { group: "default", messageCount: 4000 }),
                        topic("audit.log", { group: "audit", messageCount: 0 }),
                        topic("audit.trail", { group: "audit", messageCount: 12 }),
                        topic("telemetry.raw", { group: "telemetry", messageCount: 0 }),
                    ],
                }),
            ),
            http.get("/api/clusters/1/groups", () =>
                HttpResponse.json({
                    groups: [
                        group("default", { default: true }),
                        group("audit", { members: [1, 2] }),
                        group("telemetry", { members: [1, 2] }),
                    ],
                }),
            ),
        );
        renderApp("/c/1");

        const data = await findCard("Data by group");
        expect(
            await data.findByRole("link", { name: /^default 4,000 messages · 1 topic/ }),
        ).toBeVisible();
        expect(
            data.getByRole("link", { name: /^audit at least 12 messages · 2 topics/ }),
        ).toBeVisible();
        expect(data.getByRole("link", { name: /^telemetry not counted · 1 topic/ })).toBeVisible();
    });

    it("marks a cluster group with no leader in red", async () => {
        connected(rights());
        clusterReads();
        const cluster = group("cluster", { cluster: true, leader: null });
        server.use(
            http.get("/api/clusters/1/groups", () =>
                HttpResponse.json({ groups: [cluster, ...GROUPS] }),
            ),
        );
        renderApp("/c/1");

        const health = await findCard("Health");
        const row = await health.findByRole("link", { name: "Cluster group No leader" });
        expect(within(row).getByText("No leader")).toHaveClass(/badge/, /danger/);
        expect(card("Leadership").getByText("none")).toBeVisible();
    });

    it("marks the counts a certificate may not read, and reads only what it may", async () => {
        // No health, groups or topics handler: a call would fail the test.
        connected(noRights());
        renderApp("/c/1");

        const resources = await findCard("Resources");
        expect(
            await resources.findByRole("link", { name: "ACL records Only your own records 0" }),
        ).toBeVisible();
        expect(resources.getAllByText("No access")).toHaveLength(3);
        expect(resources.queryByRole("link", { name: /^Nodes/ })).toBeNull();
        expect(card("Health").getAllByText("No access")).toHaveLength(3);
        // Nothing was checked, and the card says why for each read.
        const attention = await findCard("Needs attention");
        expect(attention.getByText("Nothing could be checked.")).toBeVisible();
        expect(attention.getByText("No ACL records.")).toBeVisible();
        expect(attention.getByText(`Not checked: Topics: ${NO_TOPICS_LINE}`)).toBeVisible();
        expect(
            card("Leadership").getByText("Your certificate cannot read the cluster's health here."),
        ).toBeVisible();
        expect(card("Data by group").getByText(NO_TOPICS_LINE)).toBeVisible();
        expect(screen.queryByRole("button", { name: "Create topic" })).toBeNull();
        expect(
            card("Your access to prod-eu").getByText("Your certificate has no rights here"),
        ).toBeVisible();
        expect(screen.queryByRole("alert")).toBeNull();
    });

    it("reads the rights again from the access box", async () => {
        const calls = connected(noRights(), rights({ admin: false }));
        clusterReads();
        // Every certificate may list the ACL records: read again with the new rights.
        let acls = 0;
        server.use(
            http.get("/api/clusters/1/acls", () => {
                acls += 1;
                return HttpResponse.json({ version: 87, view: "own", rules: [] });
            }),
        );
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
        await expect.poll(() => acls).toBe(2);
    });

    it("reads again what the new rights decide: Edit on the cluster's page, and adding clusters", async () => {
        connected(noRights());
        // The backend stores admin on * when the refresh reads it.
        let admin = false;
        const reads = { session: 0, certificate: 0 };
        server.use(
            http.get("/api/clusters/1/me", ({ request }) => {
                if (new URL(request.url).searchParams.get("refresh") === "true") {
                    admin = true;
                }

                return HttpResponse.json(admin ? rights() : noRights());
            }),
            http.get("/api/session", () => {
                reads.session += 1;
                return HttpResponse.json(session({ admin, canAddCluster: admin }));
            }),
            http.get("/api/clusters/1/certificate", () => {
                reads.certificate += 1;
                return HttpResponse.json(certificate({ spiffeId: PRINCIPAL, adminAll: admin }));
            }),
        );
        // The access box stands on the cluster last opened.
        window.localStorage.setItem(selectedClusterKey(7), "1");
        const user = userEvent.setup();
        renderApp("/clusters/1");

        expect(await screen.findByRole("heading", { name: "prod-eu", level: 1 })).toBeVisible();
        const access = await findCard("Your access to prod-eu");
        await access.findByText("Your certificate has no rights here");
        expect(screen.queryByRole("button", { name: "Edit" })).toBeNull();
        await user.click(access.getByRole("button", { name: "Read your rights again" }));

        expect(await screen.findByRole("button", { name: "Edit" })).toBeVisible();
        expect(reads.certificate).toBe(2);
        await expect.poll(() => reads.session).toBe(2);
        const main = within(screen.getByRole("navigation", { name: "Main" }));
        await user.click(main.getByRole("link", { name: "Clusters" }));
        expect(await screen.findByRole("link", { name: "Connect to a new cluster" })).toBeVisible();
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
    it("lists the nodes, filtered and sorted, and shows the one chosen under the list", async () => {
        connected(rights());
        clusterReads();
        server.use(
            http.get("/api/clusters/1/nodes/3/health", () =>
                HttpResponse.json({
                    state: "degraded",
                    reasons: ["extensionMissing", "groupNotOpen"],
                    unknownReasonBits: 0,
                }),
            ),
        );
        const user = userEvent.setup();
        const router = renderApp("/c/1/nodes");

        const list = await findCard("Nodes");
        expect(await list.findByText("3 nodes · 3 voting · 0 read-only")).toBeVisible();
        // The node the list came from is marked.
        expect(column(list, 1)).toEqual([
            "10.0.4.11:7480Answered",
            "10.0.4.12:7480",
            "10.0.4.13:7480",
        ]);
        await user.click(list.getByRole("button", { name: "Health" }));
        expect(column(list, 1)[0]).toBe("10.0.4.13:7480");
        await user.selectOptions(list.getByLabelText("Health"), "Not OK");
        // The filter goes in the address, which the list follows once it is drawn again.
        await waitFor(() => {
            expect(column(list, 1)).toEqual(["10.0.4.13:7480"]);
        });
        expect(list.getByText("1 of 3 nodes shown · 3 voting · 0 read-only")).toBeVisible();
        expect(router.state.location.search).toBe("?health=notOk");

        // A click anywhere on the row chooses it.
        await user.click(list.getByText("12 s"));
        const panel = await findCard("Node 10.0.4.13:7480");
        expect(list.getByRole("radio", { name: "Select 10.0.4.13:7480" })).toBeChecked();
        expect(router.state.location.search).toBe("?health=notOk&node=3");
        expect(panel.getByText("Voting member")).toBeVisible();
        await user.click(panel.getByRole("tab", { name: "Health" }));
        expect(
            await panel.findByText("An extension a topic enables is not loaded on this node."),
        ).toBeVisible();
        expect(
            panel.getByText(
                "A data group this node is a member of is not open on it: its copy is closed, lost or held out.",
            ),
        ).toBeVisible();
        await user.click(panel.getByRole("tab", { name: "Groups" }));
        const groups = await findCard("Groups");
        expect(rowOf(groups, "default").getByText("Leader")).toBeVisible();
        expect(rowOf(groups, "telemetry").getByText("Learner")).toBeVisible();
        // The group the node reported as not open on it is named here.
        expect(rowOf(groups, "telemetry").getByText("Not open")).toBeVisible();
        expect(rowOf(groups, "default").getByText("Open")).toBeVisible();
        expect(groups.queryByText("audit")).toBeNull();
        await user.click(groups.getByText("telemetry"));
        expect(await findCard("Group telemetry")).toBeTruthy();
        expect(router.state.location.pathname).toBe("/c/1/groups");
        expect(router.state.location.search).toBe("?group=telemetry");
    });

    it("finds a node by address or ID, and closes the chosen node's panel", async () => {
        connected(rights());
        clusterReads();
        const user = userEvent.setup();
        const router = renderApp("/c/1/nodes?node=2");

        expect(await findCard("Node 10.0.4.12:7480")).toBeTruthy();
        const list = card("Nodes");
        await user.type(list.getByLabelText("Find"), "4.11");
        expect(column(list, 1)).toEqual(["10.0.4.11:7480Answered"]);
        await user.selectOptions(list.getByLabelText("Health"), "Not OK");
        expect(await list.findByText("No node matches the filters.")).toBeVisible();
        expect(router.state.location.search).toBe("?node=2&health=notOk");
        await user.selectOptions(list.getByLabelText("Health"), "Any");
        await user.click(card("Node 10.0.4.12:7480").getByRole("button", { name: "Close" }));
        await waitFor(() => {
            expect(screen.queryByRole("region", { name: "Node 10.0.4.12:7480" })).toBeNull();
        });
        expect(router.state.location.search).toBe("");
    });

    it("says when the cluster lists no node with the chosen ID", async () => {
        connected(rights());
        clusterReads();
        renderApp("/c/1/nodes?node=42");

        expect(
            await (await findCard("Node 42")).findByText("The cluster lists no node with this ID."),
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
        const reads = { session: 0, clusters: 0 };
        server.use(
            http.get("/api/session", () => {
                reads.session += 1;
                return HttpResponse.json(session());
            }),
            http.get("/api/clusters", () => {
                reads.clusters += 1;
                return HttpResponse.json([item(1, "prod-eu", CONNECTED)]);
            }),
            http.get("/api/clusters/1/nodes", () => HttpResponse.json({ nodes: NODES })),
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
        await screen.findByRole("heading", { name: "Groups", level: 1 });
        await expect.poll(() => calls.me).toBe(2);
        // What the stored rights decide is read again: the directory and the session.
        await expect.poll(() => reads.clusters).toBe(2);
        await expect.poll(() => reads.session).toBe(2);
    });

    it("lists the groups and shows the one chosen: its details, its nodes and its topics", async () => {
        connected(rights());
        clusterReads();
        // The topic a row opens.
        server.use(
            http.get("/api/clusters/1/topics/orders.eu.created", () =>
                HttpResponse.json(topic("orders.eu.created", { group: "telemetry" })),
            ),
            http.get("/api/clusters/1/topics/orders.eu.created/acls", () =>
                HttpResponse.json({ version: 87, view: "all", rules: [] }),
            ),
            http.get(
                "/api/clusters/1/topics/orders.eu.created/sample",
                () => new HttpResponse(null, { status: 204 }),
            ),
        );
        const user = userEvent.setup();
        const router = renderApp("/c/1/groups?state=degraded");

        const list = await findCard("Groups");
        expect(await list.findByText("1 of 3 groups shown.", { exact: false })).toBeVisible();
        expect(list.getByText("zone eu-1, tag ssd")).toBeVisible();
        // Nodes go by address; one the node list does not hold, by its id.
        expect(rowOf(list, "telemetry").getByText("Node 99")).toBeVisible();
        await user.click(list.getByRole("radio", { name: "Select telemetry" }));
        const panel = await findCard("Group telemetry");
        expect(panel.getByRole("link", { name: "10.0.4.12:7480" })).toHaveAttribute(
            "href",
            "/c/1/nodes?node=2",
        );
        await user.click(panel.getByRole("tab", { name: "Nodes" }));
        const nodes = await findCard("Nodes");
        expect(column(nodes)).toEqual([
            "10.0.4.12:7480",
            "10.0.4.11:7480",
            "Node 99",
            "10.0.4.13:7480",
        ]);
        expect(rowOf(nodes, "10.0.4.13:7480").getByText("Degraded")).toBeVisible();
        expect(rowOf(nodes, "10.0.4.13:7480").getByText("Not open")).toBeVisible();
        expect(rowOf(nodes, "10.0.4.12:7480").getByText("Open")).toBeVisible();
        expect(rowOf(nodes, "Node 99").getByText("Not known")).toBeVisible();
        await user.click(panel.getByRole("tab", { name: "Topics" }));
        const topics = await findCard("Topics");
        expect(await topics.findByText("orders.eu.created")).toBeVisible();
        expect(topics.queryByText("payments.ledger")).toBeNull();
        // A row opens its topic, from the keyboard too.
        rowOf(topics, "orders.eu.created").getByText("orders.eu.created").closest("tr")?.focus();
        await user.keyboard("{Enter}");
        expect(router.state.location.pathname).toBe("/c/1/topics/orders.eu.created");
        expect(await screen.findByRole("heading", { name: "orders.eu.created" })).toBeVisible();
    });

    it("says Not known for what a node that does not run a group cannot tell of it", async () => {
        connected(rights());
        clusterReads();
        const archive = group("archive", {
            hostedByAnsweringNode: false,
            leader: null,
            voters: [],
            members: [],
            txlogBytes: 0,
        });
        server.use(
            http.get("/api/clusters/1/groups", () =>
                HttpResponse.json({ groups: [...GROUPS, archive] }),
            ),
        );
        const user = userEvent.setup();
        renderApp("/c/1/groups");

        const list = await findCard("Groups");
        await list.findByText("archive");
        expect(list.getByRole("button", { name: "Log reserved" })).toBeVisible();
        expect(rowOf(list, "default").getByText("640 MB")).toHaveAttribute(
            "title",
            "The space the group's transaction log files reserve on the answering node: whole files of txlog_file_bytes each, not the data the group holds.",
        );
        // Leader, voters, learners, log reserved and state.
        expect(rowOf(list, "archive").getAllByText("Not known")).toHaveLength(5);
        await user.click(list.getByRole("radio", { name: "Select archive" }));
        const panel = await findCard("Group archive");
        // State, leader and log size.
        expect(panel.getAllByText("Not known")).toHaveLength(3);
        await user.click(panel.getByRole("tab", { name: "Nodes" }));
        const nodes = await findCard("Nodes");
        expect(
            nodes.getByText(
                "The node that answered does not run this group: its leader, members, log files and state are known only from a node that does.",
            ),
        ).toBeVisible();
    });

    it("says when the cluster lists no group by the chosen name", async () => {
        connected(rights());
        clusterReads();
        renderApp("/c/1/groups?group=gone");

        expect(
            await (
                await findCard("Group gone")
            ).findByText("The cluster lists no data group by this name."),
        ).toBeVisible();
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
            await screen.findByText(
                "4 MB: the largest piece of a message in one frame between nodes; a larger message goes in several",
            ),
        ).toBeVisible();
        expect(screen.getByText("1,024: appends one peer may leave unanswered")).toBeVisible();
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
        server.use(
            http.get("/api/clusters/1/me", () => HttpResponse.json(noRights())),
            http.get("/api/clusters/1/acls", () =>
                HttpResponse.json({ version: 87, view: "own", rules: [] }),
            ),
        );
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
            // The overview's reads, every certificate's (its own ACL records) and then an admin's.
            http.get("/api/clusters/1/acls", () =>
                HttpResponse.json({ version: 87, view: "own", rules: [] }),
            ),
            http.get("/api/clusters/1/topics", () => HttpResponse.json({ topics: [] })),
            http.get("/api/clusters/1/settings", () =>
                HttpResponse.json({
                    maxFrameBytes: 4 * 1024 * 1024,
                    maxInflightAppends: 1024,
                    minVoters: 2,
                    maxGroups: 16,
                }),
            ),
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
