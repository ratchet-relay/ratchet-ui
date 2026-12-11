import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { backend, CA, certificate, detail, item, KEY, noRights, pem } from "../test/clusters";
import { session } from "../test/fixtures";
import { problem, server } from "../test/server";
import { renderApp } from "../test/setupApp";

function row(name: string) {
    const cell = screen.getByText(name, { selector: "td *" });
    const found = cell.closest("tr");

    if (found === null) {
        throw new Error(`no row for ${name}`);
    }

    return within(found);
}

describe("the clusters directory", () => {
    it("lists every cluster with where the user stands, and what to do about it", async () => {
        backend(session(), [
            item(1, "prod-eu", {
                certificate: { spiffeId: "s", notAfter: "2027-03-14T12:00:00Z", expired: false },
            }),
            item(2, "staging", {
                certificate: { spiffeId: "s", notAfter: "2026-12-01T12:00:00Z", expired: true },
            }),
            item(3, "payments-eu", { trustDomain: "pay.corp.example" }),
            item(4, "research", { mode: "issued" }),
            item(5, "analytics-dr", { mode: "issued", state: "pending" }),
        ]);
        renderApp("/clusters");

        expect(await screen.findByText("prod-eu", { selector: "td *" })).toBeVisible();
        // The name is plain text: the row's menu leads to its pages.
        expect(screen.queryByRole("link", { name: "prod-eu" })).toBeNull();
        expect(row("prod-eu").getByText("Valid until Mar 14, 2027")).toBeVisible();
        expect(row("prod-eu").getByText("Uploaded")).toBeVisible();
        expect(row("staging").getByText("Expired Dec 1, 2026")).toBeVisible();
        expect(
            row("staging").getByRole("link", { name: "Replace your certificate for staging" }),
        ).toHaveAttribute("href", "/clusters/2/certificate");
        expect(row("payments-eu").getByText("pay.corp.example")).toBeVisible();
        expect(
            row("payments-eu").getByRole("link", { name: "Add your certificate for payments-eu" }),
        ).toHaveAttribute("href", "/clusters/3/certificate");
        expect(row("research").getByRole("link", { name: "Enroll on research" })).toBeVisible();
        expect(row("analytics-dr").getByText("Being set up by Ana Ruiz")).toBeVisible();
        expect(row("analytics-dr").getByText("Pending")).toBeVisible();
        expect(row("analytics-dr").queryByRole("link")).toBeNull();
        expect(screen.queryByText("Add your certificate for a cluster to start")).toBeNull();
        expect(screen.queryByRole("link", { name: "Connect to a new cluster" })).toBeNull();
    });

    it.each([
        {
            state: "connected",
            change: {
                certificate: { spiffeId: "s", notAfter: "2099-03-14T12:00:00Z", expired: false },
            },
            items: [
                ["Open overview", "/c/1"],
                ["Cluster details", "/clusters/1"],
                ["Your certificate", "/clusters/1/certificate"],
            ],
        },
        {
            state: "expired",
            change: {
                certificate: { spiffeId: "s", notAfter: "2026-12-01T12:00:00Z", expired: true },
            },
            items: [
                ["Cluster details", "/clusters/1"],
                ["Replace your certificate", "/clusters/1/certificate"],
            ],
        },
        {
            state: "not connected, uploaded",
            change: {},
            items: [
                ["Cluster details", "/clusters/1"],
                ["Add your certificate", "/clusters/1/certificate"],
            ],
        },
        {
            state: "not connected, issued",
            change: { mode: "issued" as const },
            items: [
                ["Cluster details", "/clusters/1"],
                ["Enroll", "/clusters/1/certificate"],
            ],
        },
        {
            state: "pending",
            change: { mode: "issued" as const, state: "pending" as const },
            items: [["Cluster details", "/clusters/1"]],
        },
    ])("gives a $state cluster's row a menu of where it leads", async ({ change, items }) => {
        backend(session(), [item(1, "prod-eu", change)]);
        const user = userEvent.setup();
        renderApp("/clusters");

        await user.click(await screen.findByRole("button", { name: "Actions for prod-eu" }));
        const menu = within(screen.getByRole("menu"));
        expect(menu.getAllByRole("menuitem").map((i) => i.textContent)).toEqual(
            items.map(([name]) => name),
        );

        for (const [name, href] of items) {
            expect(menu.getByRole("menuitem", { name })).toHaveAttribute("href", href);
        }
    });

    it("opens a cluster's page from its row's menu", async () => {
        const state = backend(session(), [item(3, "payments-eu")]);
        state.details[3] = detail(3, "payments-eu");
        const user = userEvent.setup();
        const router = renderApp("/clusters");

        await user.click(await screen.findByRole("button", { name: "Actions for payments-eu" }));
        await user.click(screen.getByRole("menuitem", { name: "Cluster details" }));

        expect(await screen.findByRole("heading", { name: "payments-eu", level: 1 })).toBeVisible();
        expect(router.state.location.pathname).toBe("/clusters/3");
    });

    it("tells a user with no certificate yet how to start, and an admin may add", async () => {
        backend(session({ canAddCluster: true }), [item(1, "prod-eu")]);
        renderApp("/clusters");

        expect(
            await screen.findByText("Add your certificate for a cluster to start"),
        ).toBeVisible();
        expect(screen.getByRole("link", { name: "Connect to a new cluster" })).toHaveAttribute(
            "href",
            "/clusters/add",
        );
    });

    it("lists only the user's own clusters in the switcher, the expired one marked", async () => {
        const state = backend(session(), [
            item(1, "prod-eu", {
                certificate: { spiffeId: "s", notAfter: "2027-03-14T12:00:00Z", expired: false },
            }),
            item(2, "staging", {
                certificate: { spiffeId: "s", notAfter: "2026-12-01T12:00:00Z", expired: true },
            }),
            item(3, "payments-eu"),
        ]);
        // The overview the switcher opens.
        state.details[1] = detail(1, "prod-eu");
        server.use(
            http.get("/api/clusters/1/me", () => HttpResponse.json(noRights())),
            http.get("/api/clusters/1/acls", () =>
                HttpResponse.json({ version: 87, view: "own", rules: [] }),
            ),
        );
        const user = userEvent.setup();
        const router = renderApp("/clusters");

        await user.click(await screen.findByRole("button", { name: /2 of your clusters/ }));
        const menu = screen.getByRole("menu");
        expect(within(menu).getByText("Valid until Mar 14, 2027")).toBeVisible();
        expect(within(menu).getByText("Expired Dec 1, 2026")).toBeVisible();
        expect(within(menu).queryByText("payments-eu")).toBeNull();

        await user.click(within(menu).getByRole("menuitem", { name: /prod-eu/ }));
        expect(router.state.location.pathname).toBe("/c/1");
        expect(await screen.findByRole("heading", { name: "Overview" })).toBeVisible();
    });
});

describe("a cluster's page", () => {
    it("shows what the UI stores to anyone, with no change for a user who is not admin there", async () => {
        const state = backend(session(), [item(3, "payments-eu")]);
        state.details[3] = detail(3, "payments-eu", {
            addressMap: [{ from: "10.1.4.11:7480", to: "ratchet-1.internal:7480" }],
        });
        renderApp("/clusters/3");

        expect(await screen.findByRole("heading", { name: "payments-eu", level: 1 })).toBeVisible();
        expect(screen.getByText("spiffe://corp.example/node/*")).toBeVisible();
        expect(screen.getByText("ratchet-1.internal:7480")).toBeVisible();
        expect(screen.getByText("Nov 2, 2026 by Ana Ruiz")).toBeVisible();
        expect(screen.queryByRole("button", { name: "Edit" })).toBeNull();
        expect(screen.queryByRole("button", { name: "Remove cluster" })).toBeNull();
        expect(screen.queryByRole("tab", { name: "Intermediate CA" })).toBeNull();
    });

    it.each(["/clusters/3/settings", "/clusters/3/issuer", "/clusters/9", "/clusters/x"])(
        "knows no page at %s: another tab, the issuer of an uploaded cluster, no such cluster",
        async (path) => {
            const state = backend(session(), [item(3, "payments-eu")]);
            state.details[3] = detail(3, "payments-eu");
            renderApp(path);

            expect(await screen.findByRole("heading", { name: "Page not found" })).toBeVisible();
        },
    );

    it("lets an admin there change the connection", async () => {
        const state = backend(session(), [item(3, "payments-eu")]);
        state.details[3] = detail(3, "payments-eu");
        state.certificates[3] = certificate({ adminAll: true });
        let sent: unknown = null;
        server.use(
            http.put("/api/clusters/:id", async ({ request }) => {
                sent = await request.json();
                const body = sent as { name: string };
                state.details[3] = detail(3, body.name, { nodes: ["10.1.4.12:7480"] });
                return HttpResponse.json(state.details[3]);
            }),
        );
        const user = userEvent.setup();
        renderApp("/clusters/3");

        await user.click(await screen.findByRole("button", { name: "Edit" }));
        const dialog = screen.getByRole("dialog");
        await user.clear(within(dialog).getByLabelText("Node address"));
        await user.type(within(dialog).getByLabelText("Node address"), "10.1.4.12:7480");
        await user.click(within(dialog).getByRole("button", { name: "Save" }));

        expect(await screen.findByText("payments-eu saved")).toBeVisible();
        expect(sent).toEqual({
            name: "payments-eu",
            mode: "uploaded",
            nodes: ["10.1.4.12:7480"],
            serverCa: CA,
            serverIdentity: "spiffe://corp.example/node/*",
            addressMap: [],
        });
        expect(screen.getByText("10.1.4.12:7480")).toBeVisible();
    });

    it("removes the cluster for an admin there once its name is typed", async () => {
        const state = backend(session(), [item(3, "payments-eu")]);
        state.details[3] = detail(3, "payments-eu");
        state.certificates[3] = certificate({ adminAll: true });
        server.use(
            http.delete("/api/clusters/:id", () => {
                state.clusters = [];
                return new HttpResponse(null, { status: 204 });
            }),
        );
        const user = userEvent.setup();
        const router = renderApp("/clusters/3");

        await user.click(await screen.findByRole("button", { name: "Remove cluster" }));
        const dialog = screen.getByRole("alertdialog");
        const confirm = within(dialog).getByRole("button", { name: "Remove cluster" });
        await user.click(confirm);
        expect(router.state.location.pathname).toBe("/clusters/3");

        await user.type(within(dialog).getByRole("textbox"), "payments-eu");
        await user.click(confirm);
        expect(await screen.findByText("payments-eu removed")).toBeVisible();
        expect(router.state.location.pathname).toBe("/clusters");
    });

    it("tells a refused change in the dialog", async () => {
        const state = backend(session(), [item(3, "payments-eu")]);
        state.details[3] = detail(3, "payments-eu");
        state.certificates[3] = certificate({ adminAll: true });
        server.use(
            http.put("/api/clusters/:id", () =>
                problem({
                    status: 403,
                    title: "Forbidden",
                    reason: "notAdmin",
                    detail: "spiffe://corp.example/user/ada is not admin on * on this cluster",
                }),
            ),
        );
        const user = userEvent.setup();
        renderApp("/clusters/3");

        await user.click(await screen.findByRole("button", { name: "Edit" }));
        await user.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Save" }));

        expect(
            await screen.findByText(
                "spiffe://corp.example/user/ada is not admin on * on this cluster",
            ),
        ).toBeVisible();
    });
});

describe("your certificate", () => {
    it("connects with a PEM certificate and key, refusing an encrypted key before sending", async () => {
        const state = backend(session(), [item(3, "payments-eu")]);
        state.details[3] = detail(3, "payments-eu");
        let sent: unknown = null;
        server.use(
            http.put("/api/clusters/:id/certificate", async ({ request }) => {
                sent = await request.json();
                state.certificates[3] = certificate();
                return HttpResponse.json({ certificate: state.certificates[3] }, { status: 201 });
            }),
        );
        const user = userEvent.setup();
        renderApp("/clusters/3/certificate");

        expect(
            await screen.findByRole("heading", { name: "Add your certificate for payments-eu" }),
        ).toBeVisible();
        await user.click(screen.getByRole("button", { name: "Add certificate" }));
        expect(screen.getByText("Give the certificate.")).toBeVisible();

        await user.upload(screen.getByLabelText("Certificate (PEM)"), pem(CA, "ada.pem"));
        await user.upload(
            screen.getByLabelText("Private key (PKCS#8 PEM)"),
            pem("-----BEGIN ENCRYPTED PRIVATE KEY-----\n", "ada.key"),
        );
        expect(
            await screen.findByText(/This key is encrypted\. Convert it with: openssl pkcs8/),
        ).toBeVisible();

        await user.upload(screen.getByLabelText("Private key (PKCS#8 PEM)"), pem(KEY, "ada.key"));
        await user.click(screen.getByRole("button", { name: "Add certificate" }));

        expect(await screen.findByText("Certificate added")).toBeVisible();
        expect(sent).toEqual({ format: "pem", certificate: CA, privateKey: KEY });
        expect(await screen.findByText("spiffe://corp.example/user/ada")).toBeVisible();
        expect(screen.getByRole("link", { name: "Open payments-eu" })).toHaveAttribute(
            "href",
            "/c/3",
        );
    });

    it("says an expired certificate expired, and removes one after asking", async () => {
        const state = backend(session(), [item(3, "payments-eu")]);
        state.details[3] = detail(3, "payments-eu");
        state.certificates[3] = certificate({ notAfter: "2026-12-01T12:00:00Z" });
        server.use(
            http.delete("/api/clusters/:id/certificate", () => {
                delete state.certificates[3];
                return new HttpResponse(null, { status: 204 });
            }),
        );
        const user = userEvent.setup();
        renderApp("/clusters/3/certificate");

        expect(await screen.findByText("Your certificate expired")).toBeVisible();
        expect(screen.getByText(/Replace it to use payments-eu again/)).toBeVisible();
        expect(screen.queryByRole("link", { name: "Open payments-eu" })).toBeNull();
        expect(screen.getByRole("heading", { name: "Replace it" })).toBeVisible();

        await user.click(screen.getByRole("button", { name: "Remove certificate" }));
        await user.click(
            within(screen.getByRole("alertdialog")).getByRole("button", {
                name: "Remove certificate",
            }),
        );
        expect(await screen.findByText("Certificate removed")).toBeVisible();
        expect(
            await screen.findByRole("heading", { name: "Add your certificate for payments-eu" }),
        ).toBeVisible();
    });
});

describe("adding a cluster", () => {
    it("adds the first cluster, which makes its adder an admin", async () => {
        const state = backend(session({ canAddCluster: true }), [], "cluster");
        let sent: unknown = null;
        server.use(
            http.post("/api/clusters", async ({ request }) => {
                sent = await request.json();
                state.mode = "done";
                state.user = session({ canAddCluster: true, admin: true });
                state.clusters = [item(1, "prod-eu")];
                state.details[1] = detail(1, "prod-eu");
                state.certificates[1] = certificate({ adminAll: true });
                return HttpResponse.json({ cluster: state.details[1] }, { status: 201 });
            }),
        );
        const user = userEvent.setup();
        const router = renderApp("/clusters/add");

        await user.type(await screen.findByLabelText("Name"), "prod-eu");
        await user.type(screen.getByLabelText("Node address"), "10.1.4.11:7480");
        await user.click(screen.getByRole("button", { name: "Add another node" }));
        await user.type(screen.getByLabelText("Node address 2"), "10.1.4.12:7480");
        await user.upload(screen.getByLabelText("Server CA (PEM)"), pem(CA, "ca.pem"));
        await user.click(screen.getByRole("button", { name: "Add mapping" }));
        await user.type(screen.getByLabelText("From 1"), "10.1.4.11:7480");
        await user.type(screen.getByLabelText("To 1"), "ratchet-1.internal:7480");
        await user.upload(screen.getByLabelText("Certificate (PEM)"), pem(CA, "ada.pem"));
        await user.upload(screen.getByLabelText("Private key (PKCS#8 PEM)"), pem(KEY, "ada.key"));
        await user.click(screen.getByRole("button", { name: "Connect" }));

        expect(
            await screen.findByText("Connected to prod-eu. You are now an admin of Ratchet UI."),
        ).toBeVisible();
        expect(router.state.location.pathname).toBe("/clusters/1");
        expect(sent).toEqual({
            name: "prod-eu",
            mode: "uploaded",
            nodes: ["10.1.4.11:7480", "10.1.4.12:7480"],
            serverCa: CA,
            serverIdentity: null,
            addressMap: [{ from: "10.1.4.11:7480", to: "ratchet-1.internal:7480" }],
            certificate: { format: "pem", certificate: CA, privateKey: KEY },
        });
        expect(await screen.findByRole("heading", { name: "Admin" })).toBeVisible();
    });

    it("says a name is taken under the name, and other refusals under the form", async () => {
        backend(session({ canAddCluster: true, admin: true }), [item(1, "prod-eu")]);
        let answer = problem({ status: 409, title: "Conflict", reason: "exists" });
        server.use(http.post("/api/clusters", () => answer));
        const user = userEvent.setup();
        renderApp("/clusters/add");

        await user.type(await screen.findByLabelText("Name"), "prod-eu");
        await user.type(screen.getByLabelText("Node address"), "10.1.4.11:7480");
        await user.upload(screen.getByLabelText("Server CA (PEM)"), pem(CA, "ca.pem"));
        await user.click(screen.getByRole("radio", { name: "PKCS#12 bundle" }));
        await user.upload(
            screen.getByLabelText("Bundle (PKCS#12)"),
            new File([new Uint8Array([1, 2, 3])], "ada.p12"),
        );
        await user.type(screen.getByLabelText("Bundle password"), "secret");
        await user.click(screen.getByRole("button", { name: "Connect" }));

        expect(
            await screen.findByText(
                "A cluster named prod-eu is already in this UI. Choose another name.",
            ),
        ).toBeVisible();

        answer = problem({
            status: 502,
            title: "Bad Gateway",
            reason: "connectionFailed",
            detail: "cannot connect to 10.1.4.11:7480",
        });
        await user.type(screen.getByLabelText("Name"), "-2");
        await user.click(screen.getByRole("button", { name: "Connect" }));
        expect(await screen.findByText("cannot connect to 10.1.4.11:7480")).toBeVisible();

        // No longer a UI admin since the page loaded: a refusal, not "Could not reach".
        answer = problem({
            status: 403,
            title: "Forbidden",
            reason: "notAllowed",
            detail: "this session may not do this",
        });
        await user.click(screen.getByRole("button", { name: "Connect" }));
        expect(await screen.findByText("You're not allowed to do this")).toBeVisible();
        expect(
            screen.getByText(
                "Your session may not do this. Reload the page to see what you may do now.",
            ),
        ).toBeVisible();
        expect(screen.queryByText("Could not reach Ratchet UI")).toBeNull();
    });

    it("is not there for a user who may not add clusters", async () => {
        backend(session(), [item(1, "prod-eu")]);
        renderApp("/clusters/add");

        expect(await screen.findByRole("heading", { name: "Page not found" })).toBeVisible();
    });
});
