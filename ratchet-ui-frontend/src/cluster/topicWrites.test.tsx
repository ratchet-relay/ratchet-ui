import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { card, connected, DAY, findCard, noRights, rights, rowOf, topic } from "../test/clusters";
import { problem, server } from "../test/server";
import { renderApp } from "../test/setupApp";
import type { Group, Me, Topic } from "./queries";
import type { TopicChange, TopicDrop } from "./topicWrites";

const NAME = "orders.eu.created";
const PATH = `/api/clusters/1/topics/${NAME}`;
const GB = 1024 * 1024 * 1024;

function group(name: string, change: Partial<Group> = {}): Group {
    return {
        name,
        cluster: false,
        default: false,
        degraded: false,
        hostedByAnsweringNode: true,
        leader: 1,
        voters: [1],
        learners: [],
        members: [1],
        tagFilters: [],
        topicCount: 2,
        transferRunning: false,
        txlogBytes: 1024,
        zoneFilter: null,
        ...change,
    };
}

/** A shorter retention: 7 days to 3, removing data. */
function shorter(change: Partial<TopicChange> = {}): TopicChange {
    const settings = { maxMessageBytes: 1024 * 1024, segmentBytes: 64 * 1024 * 1024 };
    return {
        dryRun: true,
        settingsVersion: 15,
        changed: ["retention"],
        reductions: ["retention"],
        old: { ...settings, retentionMs: 7 * DAY },
        new: { ...settings, retentionMs: 3 * DAY },
        removedFiles: 96,
        removedBytes: 3.1 * GB,
        removedMessages: 7912004,
        measured: true,
        ...change,
    };
}

function dropped(change: Partial<TopicDrop> = {}): TopicDrop {
    return {
        dryRun: true,
        partitions: 12,
        messageCount: 18402331,
        bytes: 7.4 * GB,
        aclRules: 3,
        activeConsumers: 2,
        cursors: 4,
        stagedTransactions: 0,
        preparedTransactions: 1,
        droppedGroup: null,
        droppedGroupBytes: 0,
        measured: true,
        ...change,
    };
}

/** A topic admin of `orders.*` alone, who may not read the groups. */
function ordersAdmin(): Me {
    const base = noRights();
    return {
        ...base,
        topicAdmin: ["orders.*"],
        rules: [{ principal: base.principal, topic: "orders.*", actions: ["admin"] }],
        can: { ...base.can, topicAdmin: ["orders.*"], acls: "scoped" },
    };
}

/** prod-eu with the topic page of `found`: no sample message, no ACL records; counts its reads. */
function topicPage(me: Me, found: Topic = topic(NAME)) {
    connected(me);
    const reads = { topic: 0 };
    server.use(
        http.get(`/api/clusters/1/topics/${found.name}`, () => {
            reads.topic += 1;
            return HttpResponse.json(found);
        }),
        http.get(`/api/clusters/1/topics/${found.name}/acls`, () =>
            HttpResponse.json({ version: 87, view: "all", rules: [] }),
        ),
        http.get(
            `/api/clusters/1/topics/${found.name}/sample`,
            () => new HttpResponse(null, { status: 204 }),
        ),
        http.get("/api/clusters/1/topics", () => HttpResponse.json({ topics: [found] })),
        http.get("/api/clusters/1/settings", () =>
            HttpResponse.json({
                maxFrameBytes: 4 * 1024 * 1024,
                maxGroups: 64,
                maxInflightAppends: 1024,
                minVoters: 3,
            }),
        ),
    );
    return reads;
}

/** Answers the topic's settings changes with `answer`; keeps each body and whether it was a dry run. */
function alters(answer: (body: unknown, dryRun: boolean) => Response) {
    const calls: { body: unknown; dryRun: boolean }[] = [];
    server.use(
        http.patch(PATH, async ({ request }) => {
            const body: unknown = await request.json();
            const dryRun = new URL(request.url).searchParams.get("dryRun") === "true";
            calls.push({ body, dryRun });
            return answer(body, dryRun);
        }),
    );
    return calls;
}

describe("creating a topic", () => {
    it("sends only what the admin set, then opens the new topic", async () => {
        const created = topic("orders.eu.returns", { group: "payments", partitions: 6 });
        topicPage(rights(), created);
        const bodies: unknown[] = [];
        server.use(
            http.get("/api/clusters/1/groups", () =>
                HttpResponse.json({
                    groups: [group("payments"), group("cluster", { cluster: true })],
                }),
            ),
            http.post("/api/clusters/1/topics", async ({ request }) => {
                bodies.push(await request.json());
                return HttpResponse.json(created, { status: 201 });
            }),
        );
        renderApp("/c/1/topics");
        const user = userEvent.setup();

        await user.click(await screen.findByRole("button", { name: "Create topic" }));
        const dialog = within(screen.getByRole("dialog", { name: "Create topic" }));
        await user.type(dialog.getByLabelText("Name"), "orders.eu.returns");
        expect(dialog.queryByRole("option", { name: "cluster" })).toBeNull();
        await user.selectOptions(dialog.getByLabelText("Group"), "payments");
        await user.type(dialog.getByLabelText("Partitions"), "6");
        await user.selectOptions(dialog.getByLabelText("Retention"), "time");
        await user.type(dialog.getByLabelText("Keep messages for"), "3");
        await user.type(dialog.getByLabelText("Max message size"), "512");
        await user.selectOptions(dialog.getByLabelText("Max message size unit"), "KB");
        await user.click(dialog.getByRole("button", { name: "Encryption and extensions" }));
        await user.selectOptions(dialog.getByLabelText("Encryption at rest"), "on");
        await user.type(dialog.getByLabelText("Extensions"), "protobuf{Enter}");
        await user.click(dialog.getByRole("button", { name: "Create topic" }));

        expect(await screen.findByText("orders.eu.returns on prod-eu.")).toBeVisible();
        expect(bodies).toEqual([
            {
                name: "orders.eu.returns",
                group: "payments",
                partitions: 6,
                retentionMs: 3 * DAY,
                maxMessageBytes: 512 * 1024,
                encryption: "on",
                extensions: ["protobuf"],
            },
        ]);
        expect(await screen.findByRole("heading", { name: "orders.eu.returns" })).toBeVisible();
        expect(screen.queryByRole("dialog")).toBeNull();
    });

    it("tells a topic admin where they may create, and shows the server's refusal", async () => {
        // The groups are not read: the certificate may not.
        connected(ordersAdmin());
        server.use(
            http.get("/api/clusters/1/topics", () => HttpResponse.json({ topics: [] })),
            http.post("/api/clusters/1/topics", () =>
                problem({
                    status: 403,
                    title: "Denied",
                    detail: "admin on payments.x is not granted",
                    reason: "denied",
                }),
            ),
        );
        renderApp("/c/1/topics");
        const user = userEvent.setup();

        await user.click(await screen.findByRole("button", { name: "Create topic" }));
        const dialog = within(screen.getByRole("dialog", { name: "Create topic" }));
        expect(dialog.getByLabelText("Name")).toHaveAccessibleDescription(
            /You can create topics under orders\.\*/,
        );
        await user.click(dialog.getByRole("button", { name: "Create topic" }));
        expect(dialog.getByText("Give the topic a name.")).toBeVisible();

        await user.type(dialog.getByLabelText("Name"), "payments.x");
        await user.type(dialog.getByRole("textbox", { name: "Group" }), "payments");
        await user.click(dialog.getByRole("button", { name: "Create topic" }));
        expect(await dialog.findByText("Your certificate may not do this")).toBeVisible();
        expect(dialog.getByText("admin on payments.x is not granted")).toBeVisible();
    });

    it("is not offered without a right to administer topics", async () => {
        const base = noRights();
        connected({ ...base, publish: ["orders.*"], can: { ...base.can, publish: ["orders.*"] } });
        server.use(
            http.get("/api/clusters/1/topics", () =>
                HttpResponse.json({
                    topics: [topic(NAME, { can: { admin: false, publish: true, consume: false } })],
                }),
            ),
        );
        renderApp("/c/1/topics");
        const user = userEvent.setup();

        const list = await findCard("Topics you can see");
        await user.click(
            await rowOf(list, NAME).findByRole("button", { name: `Actions for ${NAME}` }),
        );
        expect(screen.getByRole("menuitem", { name: "Open" })).toBeVisible();
        expect(screen.queryByRole("menuitem", { name: "Drop topic" })).toBeNull();
        expect(screen.queryByRole("button", { name: "Create topic" })).toBeNull();
    });
});

describe("changing a topic's settings", () => {
    it("previews a shorter retention, then asks before removing data", async () => {
        topicPage(rights());
        const calls = alters((_, dryRun) => HttpResponse.json(shorter({ dryRun })));
        renderApp(`/c/1/topics/${NAME}`);
        const user = userEvent.setup();

        const settings = await findCard("Settings");
        expect(settings.getByLabelText("Retention")).toHaveValue("time");
        expect(settings.getByLabelText("Retention unit")).toHaveValue("days");
        const kept = settings.getByLabelText("Keep messages for");
        await user.clear(kept);
        await user.type(kept, "3");
        await user.click(settings.getByRole("button", { name: "Preview change" }));

        expect(await settings.findByText("7 days → 3 days")).toBeVisible();
        expect(settings.getByText(/removes at once 7,912,004 messages/)).toBeVisible();
        await user.click(settings.getByRole("button", { name: "Apply" }));

        const dialog = within(
            screen.getByRole("alertdialog", { name: `Remove data from ${NAME}?` }),
        );
        expect(dialog.getByText("3.1 GB in 96 files")).toBeVisible();
        expect(calls).toHaveLength(1);
        await user.click(dialog.getByRole("button", { name: "Apply and remove data" }));

        expect(
            await screen.findByText(`${NAME}: 7,912,004 messages removed (3.1 GB).`),
        ).toBeVisible();
        expect(calls).toEqual([
            { body: { settingsVersion: 14, retentionMs: 3 * DAY }, dryRun: true },
            {
                body: { settingsVersion: 14, retentionMs: 3 * DAY, confirmReductions: true },
                dryRun: false,
            },
        ]);
    });

    it("asks when the server's guard answers a change made without a preview", async () => {
        topicPage(rights());
        const calls = alters((body) =>
            (body as { confirmReductions?: boolean }).confirmReductions === true
                ? HttpResponse.json(shorter({ dryRun: false, measured: false }))
                : problem({
                      status: 409,
                      title: "Confirm",
                      reason: "confirmReduction",
                      impact: shorter(),
                  }),
        );
        renderApp(`/c/1/topics/${NAME}`);
        const user = userEvent.setup();

        const settings = await findCard("Settings");
        await user.selectOptions(settings.getByLabelText("Retention unit"), "hours");
        await user.click(settings.getByRole("button", { name: "Apply" }));

        const dialog = within(
            await screen.findByRole("alertdialog", { name: `Remove data from ${NAME}?` }),
        );
        expect(dialog.getByText("7,912,004")).toBeVisible();
        await user.click(dialog.getByRole("button", { name: "Apply and remove data" }));
        expect(
            await screen.findByText(`${NAME}: data was removed; the amount was not measured.`),
        ).toBeVisible();
        expect(calls.map((c) => c.body)).toEqual([
            { settingsVersion: 14, retentionMs: 7 * 60 * 60 * 1000 },
            { settingsVersion: 14, retentionMs: 7 * 60 * 60 * 1000, confirmReductions: true },
        ]);
    });

    it("says when someone changed the topic first, and reads it again on Reload", async () => {
        const reads = topicPage(rights());
        alters(() => problem({ status: 409, title: "Stale", reason: "staleVersion", version: 15 }));
        renderApp(`/c/1/topics/${NAME}`);
        const user = userEvent.setup();

        const settings = await findCard("Settings");
        await user.selectOptions(settings.getByLabelText("Retention"), "forever");
        await user.click(settings.getByRole("button", { name: "Apply" }));

        expect(
            await settings.findByText("Changed by someone else since you opened it"),
        ).toBeVisible();
        const before = reads.topic;
        await user.click(settings.getByRole("button", { name: "Reload" }));
        await expect.poll(() => reads.topic).toBe(before + 1);
    });

    it("says there is nothing to change, without a call", async () => {
        topicPage(rights());
        const calls = alters(() => HttpResponse.json(shorter()));
        renderApp(`/c/1/topics/${NAME}`);
        const user = userEvent.setup();

        const settings = await findCard("Settings");
        await user.click(settings.getByRole("button", { name: "Preview change" }));
        expect(settings.getByText(/Nothing to change/)).toBeVisible();
        expect(calls).toHaveLength(0);
    });

    it("shows the settings read only, and no Danger zone, without admin on the topic", async () => {
        topicPage(
            rights({ admin: false }),
            topic(NAME, { can: { admin: false, publish: true, consume: true } }),
        );
        renderApp(`/c/1/topics/${NAME}`);

        const settings = await findCard("Settings");
        expect(settings.getByText("7 days")).toBeVisible();
        expect(settings.queryByRole("button", { name: "Apply" })).toBeNull();
        expect(card("Details").queryByRole("button", { name: "Change" })).toBeNull();
        expect(screen.queryByRole("region", { name: "Danger zone" })).toBeNull();
    });
});

describe("a topic's extensions", () => {
    it("checks the change, then saves it with the version read", async () => {
        topicPage(rights());
        const calls: { body: unknown; dryRun: boolean }[] = [];
        server.use(
            http.put(`${PATH}/extensions`, async ({ request }) => {
                const dryRun = new URL(request.url).searchParams.get("dryRun") === "true";
                calls.push({ body: await request.json(), dryRun });
                return HttpResponse.json({
                    dryRun,
                    extensionVersion: dryRun ? 3 : 4,
                    added: 1,
                    removed: 1,
                    enabledCount: 1,
                });
            }),
        );
        renderApp(`/c/1/topics/${NAME}`);
        const user = userEvent.setup();

        await user.click(
            await (await findCard("Details")).findByRole("button", { name: "Change" }),
        );
        const dialog = within(screen.getByRole("dialog", { name: `Extensions of ${NAME}` }));
        await user.click(dialog.getByRole("button", { name: "Remove protobuf" }));
        await user.type(dialog.getByLabelText("Enabled extensions"), "json{Enter}");
        await user.click(dialog.getByRole("button", { name: "Check change" }));

        expect(await dialog.findByText(/Adds 1, removes 1/)).toBeVisible();
        await user.click(dialog.getByRole("button", { name: "Save extensions" }));
        expect(await screen.findByText(`${NAME} is at extension version 4.`)).toBeVisible();
        const body = { extensionVersion: 3, enable: ["json"], disable: ["protobuf"] };
        expect(calls).toEqual([
            { body, dryRun: true },
            { body, dryRun: false },
        ]);
    });
});

describe("dropping a topic", () => {
    it("shows what goes, takes the typed name, and leaves for the topics", async () => {
        topicPage(rights());
        const deletes: string[] = [];
        server.use(
            http.delete(PATH, ({ request }) => {
                const query = new URL(request.url).searchParams;
                deletes.push(query.toString());
                return HttpResponse.json(
                    query.get("dryRun") === "true"
                        ? dropped({ droppedGroup: "orders", droppedGroupBytes: 2048 })
                        : dropped({ dryRun: false, measured: false, messageCount: 0, bytes: 0 }),
                );
            }),
        );
        renderApp(`/c/1/topics/${NAME}`);
        const user = userEvent.setup();

        await user.click(
            await (await findCard("Danger zone")).findByRole("button", { name: "Drop this topic" }),
        );
        const dialog = within(screen.getByRole("alertdialog", { name: `Drop ${NAME}?` }));
        expect(await dialog.findByText("18,402,331 (7.4 GB)")).toBeVisible();
        expect(dialog.getByText("4, with 2 active consumers")).toBeVisible();
        expect(dialog.getByText("1 prepared, 0 staged")).toBeVisible();
        expect(dialog.getByText(/orders \(its last topic; 2 KB/)).toBeVisible();
        const drop = dialog.getByRole("button", { name: "Drop topic" });
        expect(drop).toBeDisabled();
        await user.type(dialog.getByLabelText(`Type ${NAME} to confirm`), NAME);
        await user.click(drop);

        expect(
            await screen.findByText(`${NAME} is gone; the amount removed was not measured.`),
        ).toBeVisible();
        expect(await screen.findByRole("heading", { name: "Topics" })).toBeVisible();
        expect(deletes).toEqual(["dryRun=true", `confirm=${NAME}`]);
    });

    it("starts from a row's menu on the topics", async () => {
        topicPage(rights());
        server.use(http.delete(PATH, () => HttpResponse.json(dropped())));
        renderApp("/c/1/topics");
        const user = userEvent.setup();

        const list = await findCard("Topics you can see");
        await user.click(
            await rowOf(list, NAME).findByRole("button", { name: `Actions for ${NAME}` }),
        );
        await user.click(screen.getByRole("menuitem", { name: "Drop topic" }));
        const dialog = within(screen.getByRole("alertdialog", { name: `Drop ${NAME}?` }));
        expect(await dialog.findByText("ACL records naming it exactly")).toBeVisible();
    });
});
