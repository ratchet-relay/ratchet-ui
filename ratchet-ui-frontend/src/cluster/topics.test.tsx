import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import {
    card,
    connected,
    DAY,
    findCard,
    noRights,
    PRINCIPAL,
    rights,
    rowOf,
    topic,
} from "../test/clusters";
import { problem, server } from "../test/server";
import { renderApp } from "../test/setupApp";
import type { AclTable, Group, Me, NodeInfo, Topic, TopicSample } from "./queries";

const SETTINGS = {
    maxFrameBytes: 4 * 1024 * 1024,
    maxGroups: 64,
    maxInflightAppends: 1024,
    minVoters: 3,
};

const TOPICS = [
    topic("orders.eu.created"),
    topic("payments.ledger", { group: "payments", retentionMs: -1, maxMessageBytes: 256 * 1024 }),
    topic("telemetry.edge.raw", { group: "telemetry", retentionMs: DAY, partitions: 24 }),
    topic("inventory.snapshots", { retentionMs: null }),
];

/** Three nodes, as the cluster lists them. */
const NODES: NodeInfo[] = [1, 2, 3].map((id) => ({
    id,
    address: `10.0.4.1${String(id)}:7480`,
    voting: true,
    readOnly: false,
    answering: id === 1,
    health: "ok",
    healthReportAgeMs: 2000,
}));

/** The default group, run by the answering node and by all three nodes. */
const GROUP_DEFAULT: Group = {
    name: "default",
    cluster: false,
    default: true,
    degraded: false,
    hostedByAnsweringNode: true,
    leader: 1,
    voters: [1, 2, 3],
    learners: [],
    membersNotOpen: [],
    members: [1, 2, 3],
    tagFilters: [],
    topicCount: 1,
    transferRunning: false,
    txlogBytes: 1024,
    zoneFilter: null,
};

/** The bytes as the API sends a value. */
function base64(bytes: Uint8Array): string {
    return btoa(String.fromCharCode(...bytes));
}

const JSON_VALUE = '{"orderId": "EU-20391", "total": 129.90}';

function sample(change: Partial<TopicSample> = {}): TopicSample {
    const bytes = new TextEncoder().encode(JSON_VALUE);
    return {
        sequence: 18402330,
        commitTime: "2026-12-10T14:31:58Z",
        messageId: "01JEX4R9Q7M2T8K3W5N6P0ZB1C",
        valueSize: bytes.length,
        schemaVersion: 4,
        value: base64(bytes),
        text: JSON_VALUE,
        ...change,
    };
}

function table(change: Partial<AclTable> = {}): AclTable {
    return {
        version: 87,
        view: "all",
        rules: [
            { principal: PRINCIPAL, topic: "*", actions: ["admin"] },
            {
                principal: "spiffe://corp.example/svc/checkout",
                topic: "orders.*",
                actions: ["publish"],
            },
            {
                principal: "spiffe://corp.example/svc/ledger",
                topic: "payments.*",
                actions: ["publish", "consume"],
            },
        ],
        ...change,
    };
}

/** A certificate with only publish on `orders.eu.created`. */
function publishOnly(): Me {
    const base = noRights();
    return {
        ...base,
        publish: ["orders.eu.created"],
        rules: [{ principal: PRINCIPAL, topic: "orders.eu.created", actions: ["publish"] }],
        can: { ...base.can, publish: ["orders.eu.created"] },
    };
}

/** prod-eu with one topic, `orders.eu.created`, its rules and its sample message as given. */
function oneTopic(me: Me, found: Topic, last: () => Response) {
    connected(me);
    const calls = { sample: [] as string[] };
    server.use(
        http.get("/api/clusters/1/settings", () => HttpResponse.json(SETTINGS)),
        http.get("/api/clusters/1/topics/orders.eu.created", () => HttpResponse.json(found)),
        http.get("/api/clusters/1/topics/orders.eu.created/acls", () =>
            HttpResponse.json(table({ rules: table().rules.slice(0, 2) })),
        ),
        http.get("/api/clusters/1/topics/orders.eu.created/sample", ({ request }) => {
            calls.sample.push(new URL(request.url).searchParams.get("budgetBytes") ?? "");
            return last();
        }),
    );
    return calls;
}

describe("the topics", () => {
    it("lists the topics the certificate sees, filtered by name and group", async () => {
        connected(rights());
        server.use(http.get("/api/clusters/1/topics", () => HttpResponse.json({ topics: TOPICS })));
        renderApp("/c/1/topics");
        const user = userEvent.setup();

        const list = await findCard("Topics you can see");
        expect(await list.findByText("4 topics.", { exact: false })).toBeVisible();
        expect(rowOf(list, "orders.eu.created").getByText("7 days")).toBeVisible();
        expect(rowOf(list, "orders.eu.created").getByText("18,402,331")).toBeVisible();
        expect(rowOf(list, "payments.ledger").getByText("Forever")).toBeVisible();
        expect(rowOf(list, "payments.ledger").getByText("256 KB")).toBeVisible();
        expect(rowOf(list, "telemetry.edge.raw").getByText("1 day")).toBeVisible();
        expect(rowOf(list, "inventory.snapshots").getByText("Server default")).toBeVisible();

        await user.type(screen.getByLabelText("Filter"), "ORDERS");
        expect(list.getByText("1 of 4 topics.", { exact: false })).toBeVisible();
        expect(list.queryByText("payments.ledger")).toBeNull();

        await user.clear(screen.getByLabelText("Filter"));
        await user.selectOptions(screen.getByLabelText("Group"), "payments");
        // The group goes in the address, which the list follows once it is drawn again.
        await waitFor(() => {
            expect(list.queryByText("orders.eu.created")).toBeNull();
        });
        expect(list.getByText("payments.ledger")).toBeVisible();

        await user.type(screen.getByLabelText("Filter"), "nothing");
        expect(list.getByText("No topic matches the filter.")).toBeVisible();
    });

    it("opens a topic from its row, which has no menu", async () => {
        oneTopic(rights(), topic("orders.eu.created"), () => HttpResponse.json(sample()));
        server.use(http.get("/api/clusters/1/topics", () => HttpResponse.json({ topics: TOPICS })));
        const router = renderApp("/c/1/topics");
        const user = userEvent.setup();

        const list = await findCard("Topics you can see");
        const row = await list.findByRole("row", { name: /^orders\.eu\.created / });
        expect(within(row).queryByRole("button")).toBeNull();
        expect(within(row).queryByRole("link")).toBeNull();
        await user.click(row);

        expect(router.state.location.pathname).toBe("/c/1/topics/orders.eu.created");
        expect(await screen.findByRole("heading", { name: "orders.eu.created" })).toBeVisible();
    });

    it("opens filtered to the group in the address", async () => {
        connected(rights());
        server.use(http.get("/api/clusters/1/topics", () => HttpResponse.json({ topics: TOPICS })));
        renderApp("/c/1/topics?group=telemetry");

        const list = await findCard("Topics you can see");
        expect(await list.findByText("telemetry.edge.raw")).toBeVisible();
        expect(list.queryByText("orders.eu.created")).toBeNull();
        expect(screen.getByLabelText("Group")).toHaveValue("telemetry");
    });

    it("opens filtered to what the Overview found", async () => {
        connected(rights());
        server.use(
            http.get("/api/clusters/1/topics", () => HttpResponse.json({ topics: TOPICS })),
            http.get("/api/clusters/1/settings", () => HttpResponse.json(SETTINGS)),
            http.get("/api/clusters/1/acls", () => HttpResponse.json(table())),
        );
        renderApp("/c/1/topics?check=forever");
        const user = userEvent.setup();

        const list = await findCard("Topics you can see");
        expect(await list.findByText("payments.ledger")).toBeVisible();
        expect(list.getByText("1 of 4 topics.", { exact: false })).toBeVisible();
        expect(screen.getByLabelText("Show")).toHaveValue("forever");

        // No record but admin on * names telemetry.edge.raw or inventory.snapshots.
        await user.selectOptions(screen.getByLabelText("Show"), "noRecords");
        expect(await list.findByText("2 of 4 topics.", { exact: false })).toBeVisible();
        expect(list.getByText("telemetry.edge.raw")).toBeVisible();
        expect(list.getByText("inventory.snapshots")).toBeVisible();
    });

    it("marks a 0 that may come from a node not running the topic's group, and checks only the rest", async () => {
        connected(rights());
        const idle = [
            topic("orders.eu.created", { messageCount: 0 }),
            topic("telemetry.edge.raw", { group: "telemetry", messageCount: 0 }),
        ];
        // default runs on all three nodes; telemetry on two, so a node 3 that answered lists 0.
        const groups = [GROUP_DEFAULT, { ...GROUP_DEFAULT, name: "telemetry", members: [1, 2] }];
        server.use(
            http.get("/api/clusters/1/topics", () => HttpResponse.json({ topics: idle })),
            http.get("/api/clusters/1/groups", () => HttpResponse.json({ groups })),
            http.get("/api/clusters/1/nodes", () => HttpResponse.json({ nodes: NODES })),
        );
        renderApp("/c/1/topics");
        const user = userEvent.setup();

        const list = await findCard("Topics you can see");
        await list.findByText("orders.eu.created");
        // Once the groups and nodes are read, the default group's 0 stands.
        expect(await rowOf(list, "orders.eu.created").findByText("0")).toBeVisible();
        expect(list.getAllByText("0?")).toHaveLength(1);
        expect(rowOf(list, "telemetry.edge.raw").getByText("0?")).toHaveAttribute(
            "title",
            "Read from one node: 0, or the node that answered does not run telemetry.",
        );

        await user.selectOptions(screen.getByLabelText("Show"), "empty");
        expect(await list.findByText("1 of 2 topics.", { exact: false })).toBeVisible();
        expect(list.getByText("orders.eu.created")).toBeVisible();
        expect(list.queryByText("telemetry.edge.raw")).toBeNull();
    });

    it("cannot tell an empty topic without the groups, so marks every 0 and offers no empty filter", async () => {
        const reader = rights();
        connected({ ...reader, can: { ...reader.can, groups: false, nodes: false } });
        server.use(
            http.get("/api/clusters/1/topics", () =>
                HttpResponse.json({ topics: [topic("orders.eu.created", { messageCount: 0 })] }),
            ),
        );
        renderApp("/c/1/topics");

        const list = await findCard("Topics you can see");
        expect(await list.findByText("0?")).toBeVisible();
        const show = screen.getByLabelText("Show");
        expect(within(show).queryByRole("option", { name: "Holding no messages" })).toBeNull();
        expect(within(show).getByRole("option", { name: "Kept forever" })).toBeInTheDocument();
    });

    it("says why the list is empty for a certificate with no topic right, and calls nothing", async () => {
        // No topics handler: a call would fail the test.
        connected(noRights());
        renderApp("/c/1/topics");

        expect(
            await screen.findByText("Your certificate has no rights on any topic here."),
        ).toBeVisible();
        expect(screen.queryByRole("alert")).toBeNull();
    });
});

describe("a topic", () => {
    it("shows its details, the user's rights, a sample message as text and its ACL records", async () => {
        oneTopic(rights(), topic("orders.eu.created"), () => HttpResponse.json(sample()));
        renderApp("/c/1/topics/orders.eu.created");
        const user = userEvent.setup();

        expect(await screen.findByRole("heading", { name: "orders.eu.created" })).toBeVisible();
        const details = await findCard("Details");
        expect(details.getByText("1042")).toBeVisible();
        expect(details.getByText("Not encrypted")).toBeVisible();
        expect(details.getByText("protobuf · v3")).toBeVisible();
        // The admin's settings form starts from the topic's values.
        const settings = card("Settings");
        expect(settings.getByLabelText("Max message size")).toHaveValue("1");
        expect(settings.getByLabelText("Max message size unit")).toHaveValue("MB");
        expect(settings.getByLabelText("Keep messages for")).toHaveValue("7");
        expect(settings.getByLabelText("Retention unit")).toHaveValue("days");
        expect(settings.getByLabelText("Segment size")).toHaveValue("64");
        expect(card("Details").getByText("consume")).toBeVisible();

        const last = await findCard("Sample message");
        expect(await last.findByText("01JEX4R9Q7M2T8K3W5N6P0ZB1C")).toBeVisible();
        expect(last.getByText(/not always the newest/)).toBeVisible();
        expect(last.getByText(JSON_VALUE)).toBeVisible();
        expect(last.getByRole("button", { name: "Download" })).toBeVisible();
        await user.click(last.getByRole("tab", { name: "Hex" }));
        expect(await last.findByText(/^00000000 7b 22 6f 72/)).toBeVisible();
        expect(last.getByText(`All ${String(JSON_VALUE.length)} bytes.`)).toBeVisible();

        const acls = await findCard("ACL records for this topic");
        expect(await acls.findByText("spiffe://corp.example/svc/checkout")).toBeVisible();
        expect(acls.getByText(/View: All records/)).toBeVisible();
    });

    it("opens a binary value in Hex, its first 64 bytes", async () => {
        const bytes = Uint8Array.from({ length: 100 }, (_, i) => i);
        oneTopic(rights(), topic("orders.eu.created"), () =>
            HttpResponse.json(sample({ value: base64(bytes), text: null, valueSize: 100 })),
        );
        renderApp("/c/1/topics/orders.eu.created");

        const last = await findCard("Sample message");
        expect(await last.findByText("First 64 of 100 bytes.", { exact: false })).toBeVisible();
        expect(last.queryByRole("tab", { name: "Text" })).toBeNull();
        expect(last.getByRole("tab", { name: "Hex" })).toHaveAttribute("aria-selected", "true");
        expect(last.getByText(/00000030 30 31 32/)).toBeVisible();
    });

    it("says an empty topic has no messages, and loads again", async () => {
        const calls = oneTopic(
            rights(),
            topic("orders.eu.created"),
            () => new HttpResponse(null, { status: 204 }),
        );
        renderApp("/c/1/topics/orders.eu.created");
        const user = userEvent.setup();

        const last = await findCard("Sample message");
        expect(await last.findByText("No messages yet.")).toBeVisible();
        await user.click(last.getByRole("button", { name: "Load again" }));
        await screen.findByText("No messages yet.");
        expect(calls.sample).toEqual(["65536", "65536"]);
    });

    it("asks for up to 1 MB when the value is larger than the first read", async () => {
        let first = true;
        const calls = oneTopic(rights(), topic("orders.eu.created"), () => {
            const answer = first
                ? sample({ value: null, text: null, valueSize: 300000 })
                : sample();
            first = false;
            return HttpResponse.json(answer);
        });
        renderApp("/c/1/topics/orders.eu.created");
        const user = userEvent.setup();

        const last = await findCard("Sample message");
        expect(
            await last.findByText("The value is larger than the 64 KB this view loads first."),
        ).toBeVisible();
        expect(last.queryByRole("button", { name: "Download" })).toBeNull();
        await user.click(last.getByRole("button", { name: "Load up to 1 MB" }));
        // The card shows again with the new read.
        expect(await screen.findByText(JSON_VALUE)).toBeVisible();
        expect(calls.sample).toEqual(["65536", "1048576"]);
    });

    it("hides the sample message from a certificate that may only publish, and calls nothing for it", async () => {
        const calls = oneTopic(
            publishOnly(),
            topic("orders.eu.created", { can: { admin: false, publish: true, consume: false } }),
            () => HttpResponse.json(sample()),
        );
        renderApp("/c/1/topics/orders.eu.created");

        const last = await findCard("Sample message");
        expect(
            last.getByText(
                "Your certificate cannot consume this topic, so its messages stay hidden.",
            ),
        ).toBeVisible();
        expect(card("Details").getByText("publish")).toBeVisible();
        expect(card("Details").queryByText("consume")).toBeNull();
        expect(await findCard("ACL records for this topic")).toBeTruthy();
        expect(calls.sample).toEqual([]);
    });

    it("says when the topic is not there", async () => {
        connected(rights());
        server.use(
            http.get("/api/clusters/1/topics/gone", () =>
                problem({ status: 404, title: "Not Found", reason: "notFound" }),
            ),
        );
        renderApp("/c/1/topics/gone");

        expect(await screen.findByRole("heading", { name: "No topic gone" })).toBeVisible();
        expect(screen.getByRole("link", { name: "All topics" })).toHaveAttribute(
            "href",
            "/c/1/topics",
        );
    });
});

describe("the ACLs", () => {
    it("shows the view, the version and the records, filtered by principal and topic", async () => {
        connected(rights());
        server.use(
            http.get("/api/clusters/1/acls", () => HttpResponse.json(table({ view: "scoped" }))),
        );
        renderApp("/c/1/acls");
        const user = userEvent.setup();

        expect(await screen.findByText("View: Records your topics cover")).toBeVisible();
        expect(screen.getByText(/Table version 87/)).toBeVisible();
        const records = card("Records");
        expect(records.getByText("3 records.", { exact: false })).toBeVisible();
        expect(
            rowOf(records, "spiffe://corp.example/svc/ledger").getByText("consume"),
        ).toBeVisible();

        await user.type(screen.getByLabelText("Principal"), "svc/");
        expect(records.getByText("2 of 3 records.", { exact: false })).toBeVisible();
        await user.type(screen.getByLabelText("Topic"), "payments");
        expect(records.getByText("spiffe://corp.example/svc/ledger")).toBeVisible();
        expect(records.queryByText("spiffe://corp.example/svc/checkout")).toBeNull();
    });

    it("opens filtered to what the Overview found", async () => {
        connected(rights());
        const billing = {
            principal: "spiffe://corp.example/svc/billing",
            topic: "billing.*",
            actions: ["consume"],
        };
        server.use(
            http.get("/api/clusters/1/acls", () =>
                HttpResponse.json(table({ rules: [...table().rules, billing] })),
            ),
            http.get("/api/clusters/1/topics", () => HttpResponse.json({ topics: TOPICS })),
        );
        renderApp("/c/1/acls?check=noTopic");
        const user = userEvent.setup();

        const records = await findCard("Records");
        expect(await records.findByText("spiffe://corp.example/svc/billing")).toBeVisible();
        expect(records.getByText("1 of 4 records.", { exact: false })).toBeVisible();

        await user.selectOptions(screen.getByLabelText("Show"), "adminAll");
        expect(await records.findByText(PRINCIPAL)).toBeVisible();
        expect(records.getByText("1 of 4 records.", { exact: false })).toBeVisible();
    });

    it("says so when the cluster refuses the list", async () => {
        connected(noRights());
        server.use(
            http.get("/api/clusters/1/acls", () =>
                problem({
                    status: 403,
                    title: "Forbidden",
                    reason: "denied",
                    rightsChanged: false,
                }),
            ),
        );
        renderApp("/c/1/acls");

        expect(
            await screen.findByText("Your certificate cannot read ACL records here."),
        ).toBeVisible();
    });
});
