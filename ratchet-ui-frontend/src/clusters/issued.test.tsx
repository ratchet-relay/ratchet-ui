import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { describe, expect, it, vi } from "vitest";
import { backend, CA, certificate, detail, item, KEY, pem, type Backend } from "../test/clusters";
import { session } from "../test/fixtures";
import { keyPair } from "../test/keys";
import { problem, server } from "../test/server";
import { renderApp } from "../test/setupApp";
import { fromBase64Url, toBase64Url } from "./enroll";
import type { ClusterDetail, Issuer } from "./queries";

type Active = NonNullable<Issuer["active"]>;
type Waiting = NonNullable<Issuer["waiting"]>;

/** The signed-in user's id, as `session()` gives it. */
const ME = 7;

const CSR = "-----BEGIN CERTIFICATE REQUEST-----\nMIIC\n-----END CERTIFICATE REQUEST-----\n";

const COMMAND =
    "rr_certgen intermediate --csr research-intermediate.csr --domain corp.example --out research-chain.pem";

/** An issued cluster, active, its intermediate CA in force. */
function issued(id: number, name: string, change: Partial<ClusterDetail> = {}): ClusterDetail {
    return detail(id, name, {
        mode: "issued",
        issuer: { ready: true, notAfter: "2027-12-01T00:00:00Z" },
        ...change,
    });
}

/** An issued cluster the user added, waiting to be finished: no chain signed yet. */
function pending(id: number, name: string, change: Partial<ClusterDetail> = {}): ClusterDetail {
    return issued(id, name, {
        state: "pending",
        createdBy: ME,
        issuer: { ready: false, notAfter: null },
        nodes: [],
        ...change,
    });
}

/** The active intermediate CA: limited to `corp.example`, in force for a year. */
function active(change: Partial<Active> = {}): Active {
    return {
        subject: "CN=Ratchet UI intermediate CA research",
        nameConstraint: "corp.example",
        notBefore: "2026-12-01T00:00:00Z",
        notAfter: "2027-12-01T00:00:00Z",
        fingerprintSha256: "AA:01",
        anchor: {
            subject: "CN=research client CA",
            fingerprintSha256: "BB:02",
            notAfter: "2036-01-01T00:00:00Z",
        },
        keyStore: "database",
        keyRef: null,
        ...change,
    };
}

/** A key waiting for its signed chain. */
function waiting(change: Partial<Waiting> = {}): Waiting {
    return {
        csr: CSR,
        csrFile: "research-intermediate.csr",
        chainFile: "research-chain.pem",
        command: COMMAND,
        notice: "Run it where the client CA's key is; the key never leaves that node.",
        publicKeySha256: "CC:03",
        keyStore: "database",
        keyRef: null,
        createdAt: "2026-12-09T10:00:00Z",
        ...change,
    };
}

function issuer(id: number, now: { active?: Active; waiting?: Waiting }): Issuer {
    return {
        clusterId: id,
        active: now.active ?? null,
        waiting: now.waiting ?? null,
        warnings: [],
    };
}

/** The backend with one cluster, `research` (id 3), as given. */
function withResearch(cluster: ClusterDetail, change: Partial<Backend> = {}) {
    const state = backend(session(), [
        item(3, "research", { mode: cluster.mode, state: cluster.state }),
    ]);
    state.details[3] = cluster;
    Object.assign(state, change);
    return state;
}

/** Catches what the page saves as a download: each file's name and contents. */
function catchDownloads(): { name: string; blob: Blob }[] {
    const saved: { name: string; blob: Blob }[] = [];
    let last: Blob | null = null;
    // jsdom has no object URLs, and a click on a download link would navigate.
    URL.createObjectURL = (object: Blob | MediaSource) => {
        last = object as Blob;
        return "blob:download";
    };
    URL.revokeObjectURL = () => undefined;
    vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(function (
        this: HTMLAnchorElement,
    ) {
        if (last !== null) {
            saved.push({ name: this.download, blob: last });
        }
    });
    return saved;
}

describe("connecting to a new cluster the UI issues certificates for", () => {
    it("asks for a trust domain, sends it with the key store, and opens the Intermediate CA", async () => {
        const state = backend(session({ canAddCluster: true, admin: true }), [item(1, "prod-eu")]);
        state.keyStores = ["database", "pkcs11"];
        let sent: unknown = null;
        server.use(
            http.post("/api/clusters", async ({ request }) => {
                sent = await request.json();
                state.clusters.push(item(3, "research", { mode: "issued", state: "pending" }));
                state.details[3] = pending(3, "research");
                state.issuers[3] = issuer(3, { waiting: waiting({ keyStore: "pkcs11" }) });
                return HttpResponse.json(
                    { cluster: state.details[3], issuer: state.issuers[3] },
                    { status: 201 },
                );
            }),
        );
        const user = userEvent.setup();
        const router = renderApp("/clusters/add");

        await user.type(await screen.findByLabelText("Name"), "research");
        await user.type(screen.getByLabelText("Node address"), "10.1.4.11:7480");
        await user.upload(screen.getByLabelText("Server CA (PEM)"), pem(CA, "ca.pem"));
        await user.click(screen.getByRole("radio", { name: "The UI issues it" }));
        expect(screen.queryByLabelText("Certificate (PEM)")).toBeNull();
        await user.click(screen.getByRole("button", { name: "Create key and CSR" }));
        expect(
            screen.getByText("Give the trust domain, or a server identity it can come from."),
        ).toBeVisible();
        expect(sent).toBeNull();

        await user.type(screen.getByLabelText("Trust domain"), "corp.example");
        await user.click(await screen.findByRole("radio", { name: "PKCS#11 token" }));
        await user.click(screen.getByRole("button", { name: "Create key and CSR" }));

        expect(
            await screen.findByText("research is pending: its key and CSR are made"),
        ).toBeVisible();
        expect(sent).toEqual({
            name: "research",
            mode: "issued",
            nodes: ["10.1.4.11:7480"],
            serverCa: CA,
            serverIdentity: null,
            addressMap: [],
            trustDomain: "corp.example",
            keyStore: "pkcs11",
        });
        expect(router.state.location.pathname).toBe("/clusters/3/issuer");
        expect(
            await screen.findByRole("heading", { name: "Certificate signing request" }),
        ).toBeVisible();
        expect(screen.getByText("PKCS#11 token")).toBeVisible();
    });

    it("takes the trust domain from the server identity, and the key to the database", async () => {
        backend(session({ canAddCluster: true, admin: true }), [item(1, "prod-eu")]);
        let sent: unknown = null;
        server.use(
            http.post("/api/clusters", async ({ request }) => {
                sent = await request.json();
                return problem({ status: 409, title: "Conflict", reason: "exists" });
            }),
        );
        const user = userEvent.setup();
        renderApp("/clusters/add");

        await user.type(await screen.findByLabelText("Name"), "research");
        await user.type(screen.getByLabelText("Node address"), "10.1.4.11:7480");
        await user.upload(screen.getByLabelText("Server CA (PEM)"), pem(CA, "ca.pem"));
        await user.type(
            screen.getByLabelText("Server identity (optional)"),
            "spiffe://corp.example/node/*",
        );
        await user.click(screen.getByRole("radio", { name: "The UI issues it" }));
        expect(
            await screen.findByText(/The intermediate CA's key is kept in this UI's database/),
        ).toBeVisible();
        expect(screen.queryByRole("radio", { name: "PKCS#11 token" })).toBeNull();
        await user.click(screen.getByRole("button", { name: "Create key and CSR" }));

        expect(
            await screen.findByText(
                "A cluster named research is already in this UI. Choose another name.",
            ),
        ).toBeVisible();
        expect(sent).toEqual({
            name: "research",
            mode: "issued",
            nodes: ["10.1.4.11:7480"],
            serverCa: CA,
            serverIdentity: "spiffe://corp.example/node/*",
            addressMap: [],
            trustDomain: null,
            keyStore: "database",
        });
    });
});

describe("the Intermediate CA tab", () => {
    it("warns of an ended intermediate CA signed without --domain, with no action for a non-admin", async () => {
        withResearch(issued(3, "research"), {
            certificates: { 3: certificate({ enrolled: true }) },
            issuers: {
                3: issuer(3, {
                    active: active({
                        nameConstraint: null,
                        notAfter: "2026-12-01T12:00:00Z",
                        keyStore: "pkcs11",
                        keyRef: "slot-0",
                    }),
                    waiting: waiting(),
                }),
            },
        });
        renderApp("/clusters/3/issuer");

        expect(await screen.findByText("The intermediate CA ended")).toBeVisible();
        expect(screen.getByText(/It ended on Dec 1, 2026/)).toBeVisible();
        expect(screen.getByText("Signed without --domain")).toBeVisible();
        expect(screen.getByText("Any trust domain")).toBeVisible();
        expect(screen.getByText("PKCS#11 token (slot-0)")).toBeVisible();
        expect(screen.queryByRole("button", { name: "Download CSR" })).toBeNull();
        expect(screen.queryByRole("button", { name: "Make a new key" })).toBeNull();
        expect(screen.queryByRole("button", { name: "Edit" })).toBeNull();
    });

    it("lets an admin there make a new key beside the active one, and drop it", async () => {
        const state = withResearch(issued(3, "research"), {
            certificates: { 3: certificate({ enrolled: true, adminAll: true }) },
            issuers: { 3: issuer(3, { active: active() }) },
            keyStores: ["database", "pkcs11"],
        });
        let sent: unknown = null;
        server.use(
            http.post("/api/clusters/:id/issuer/rekey", async ({ request }) => {
                sent = await request.json();
                state.issuers[3] = issuer(3, { active: active(), waiting: waiting() });
                return HttpResponse.json(state.issuers[3], { status: 201 });
            }),
            http.delete("/api/clusters/:id/issuer/waiting", () => {
                state.issuers[3] = issuer(3, { active: active() });
                return new HttpResponse(null, { status: 204 });
            }),
        );
        const user = userEvent.setup();
        renderApp("/clusters/3/issuer");

        expect(await screen.findByRole("heading", { name: "Intermediate CA" })).toBeVisible();
        expect(screen.getByText("corp.example")).toBeVisible();
        expect(screen.queryByText("The intermediate CA ended")).toBeNull();
        expect(screen.queryByText("Signed without --domain")).toBeNull();
        await user.click(await screen.findByRole("radio", { name: "PKCS#11 token" }));
        await user.click(screen.getByRole("button", { name: "Make a new key" }));

        expect(await screen.findByText("New key and CSR made")).toBeVisible();
        expect(sent).toEqual({ keyStore: "pkcs11" });
        expect(
            await screen.findByRole("heading", { name: "New key, waiting for its chain" }),
        ).toBeVisible();
        expect(screen.getByRole("heading", { name: "Intermediate CA" })).toBeVisible();

        await user.click(screen.getByRole("button", { name: "Drop this key" }));
        const dialog = screen.getByRole("alertdialog", { name: "Drop the waiting key?" });
        await user.click(within(dialog).getByRole("button", { name: "Drop key" }));

        expect(await screen.findByText("Key dropped")).toBeVisible();
        expect(await screen.findByRole("heading", { name: "New key" })).toBeVisible();
        expect(
            screen.queryByRole("heading", { name: "New key, waiting for its chain" }),
        ).toBeNull();
    });

    it("gives the creator the CSR and its command, and takes the signed chain", async () => {
        const state = withResearch(pending(3, "research"), {
            issuers: { 3: issuer(3, { waiting: waiting() }) },
        });
        const chain = CA + CA;
        let sent: unknown = null;
        // The first chain is for another key; the second is the right one.
        let matches = false;
        const mismatch = {
            status: 400,
            title: "Bad Request",
            reason: "issuerKeyMismatch",
            detail: "The chain's intermediate CA is not for the waiting key.",
        };
        server.use(
            http.put("/api/clusters/:id/issuer", async ({ request }) => {
                sent = await request.json();
                return matches ? HttpResponse.json(state.issuers[3]) : problem(mismatch);
            }),
        );
        const saved = catchDownloads();
        const user = userEvent.setup();
        const router = renderApp("/clusters/3/issuer");

        expect(await screen.findByText("No signed chain yet")).toBeVisible();
        expect(
            screen.getByText(
                /It stays pending until you upload the intermediate CA's signed chain/,
            ),
        ).toBeVisible();
        expect(screen.getByText(COMMAND)).toBeVisible();
        expect(
            screen.getByText(
                "Run it where the client CA's key is; the key never leaves that node.",
            ),
        ).toBeVisible();

        await user.click(screen.getByRole("button", { name: "Download CSR" }));
        expect(saved).toHaveLength(1);
        expect(saved[0]?.name).toBe("research-intermediate.csr");
        expect(await saved[0]?.blob.text()).toBe(CSR);

        await user.click(screen.getByRole("button", { name: "Upload chain" }));
        expect(screen.getByText("Give the signed chain.")).toBeVisible();
        await user.upload(screen.getByLabelText("Signed chain (PEM)"), pem(KEY, "chain.pem"));
        expect(await screen.findByText(/This file holds a private key/)).toBeVisible();
        await user.upload(screen.getByLabelText("Signed chain (PEM)"), pem(chain, "chain.pem"));
        await user.click(screen.getByRole("button", { name: "Upload chain" }));
        expect(
            await screen.findByText("The chain's intermediate CA is not for the waiting key."),
        ).toBeVisible();
        expect(sent).toEqual({ chain });

        state.details[3] = pending(3, "research", {
            issuer: { ready: true, notAfter: "2027-12-01T00:00:00Z" },
        });
        state.issuers[3] = issuer(3, { active: active() });
        matches = true;
        await user.click(screen.getByRole("button", { name: "Upload chain" }));

        expect(await screen.findByText("Chain uploaded")).toBeVisible();
        expect(router.state.location.pathname).toBe("/clusters/3/certificate");
        expect(await screen.findByRole("heading", { name: "Enroll" })).toBeVisible();
        expect(
            screen.getByText(/It stays pending until you enroll on Your certificate/),
        ).toBeVisible();
        expect(screen.queryByText("No intermediate CA in force")).toBeNull();
    });

    it("makes a new key and CSR in place of the waiting one when none is active", async () => {
        const state = withResearch(pending(3, "research"), {
            issuers: { 3: issuer(3, { waiting: waiting() }) },
        });
        const calls: string[] = [];
        server.use(
            http.delete("/api/clusters/:id/issuer/waiting", () => {
                calls.push("drop");
                state.issuers[3] = issuer(3, {});
                return new HttpResponse(null, { status: 204 });
            }),
            http.post("/api/clusters/:id/issuer/rekey", () => {
                calls.push("rekey");
                state.issuers[3] = issuer(3, { waiting: waiting({ publicKeySha256: "DD:04" }) });
                return HttpResponse.json(state.issuers[3], { status: 201 });
            }),
        );
        const user = userEvent.setup();
        renderApp("/clusters/3/issuer");

        expect(await screen.findByText("CC:03")).toBeVisible();
        await user.click(screen.getByRole("button", { name: "Make a new key" }));
        const dialog = screen.getByRole("alertdialog", { name: "Make a new key and CSR?" });
        await user.click(within(dialog).getByRole("button", { name: "Make a new key" }));

        expect(await screen.findByText("New key and CSR made")).toBeVisible();
        expect(calls).toEqual(["drop", "rekey"]);
        expect(await screen.findByText("DD:04")).toBeVisible();
    });
});

/** A challenge to sign, as the backend makes one. */
function challengeOf(algorithms: string[]) {
    const bytes = crypto.getRandomValues(new Uint8Array(32));
    return {
        bytes,
        body: {
            challengeId: "challenge-1",
            challenge: toBase64Url(bytes.buffer),
            algorithms,
            expiresAt: "2026-12-09T10:05:00Z",
        },
    };
}

/** The body of the enrollment, and whether its signature verified with the user's public key. */
interface Enrolled {
    body: Record<string, string>;
    verified: boolean;
}

const ALGORITHMS = ["ES256", "ES384", "EdDSA", "RS256"];

describe("enrolling", () => {
    it("activates the creator's pending cluster, the key signing here and never sent", async () => {
        const { pem: keyPem, publicKey } = await keyPair({ name: "ECDSA", namedCurve: "P-256" });
        const state = withResearch(
            pending(3, "research", { issuer: { ready: true, notAfter: "2027-12-01T00:00:00Z" } }),
            { issuers: { 3: issuer(3, { active: active() }) } },
        );
        const challenge = challengeOf(ALGORITHMS);
        let enrolled: Enrolled | null = null;
        server.use(
            http.post("/api/clusters/:id/certificate/challenge", () =>
                HttpResponse.json(challenge.body, { status: 201 }),
            ),
            http.put("/api/clusters/:id/certificate", async ({ request }) => {
                const body = (await request.json()) as Record<string, string>;
                const signature = fromBase64Url(body.signature ?? "");
                const algorithm = { name: "ECDSA", hash: "SHA-256" };
                const verified = await crypto.subtle.verify(
                    algorithm,
                    publicKey,
                    signature,
                    challenge.bytes,
                );
                enrolled = { body, verified };
                state.user = session({ admin: true });
                state.details[3] = issued(3, "research", { createdBy: ME });
                state.certificates[3] = certificate({ enrolled: true, adminAll: true });
                state.clusters = [item(3, "research", { mode: "issued" })];
                return HttpResponse.json({ certificate: state.certificates[3] }, { status: 201 });
            }),
        );
        const user = userEvent.setup();
        renderApp("/clusters/3/certificate");

        expect(await screen.findByRole("heading", { name: "Enroll" })).toBeVisible();
        expect(screen.getByText(/reaches research for the first time/)).toBeVisible();
        expect(screen.getByText("Stays in this browser.")).toBeVisible();
        expect(screen.queryByRole("radio", { name: "PKCS#12 bundle" })).toBeNull();
        await user.upload(screen.getByLabelText("Certificate (PEM)"), pem(CA, "ada.pem"));
        await user.upload(
            screen.getByLabelText("Private key (PKCS#8 PEM)"),
            pem(keyPem, "ada.key"),
        );
        await user.click(screen.getByRole("button", { name: "Enroll" }));

        expect(await screen.findByText("research is active")).toBeVisible();
        expect(enrolled).toEqual({
            body: {
                format: "enrollment",
                challengeId: "challenge-1",
                certificate: CA,
                signature: expect.any(String) as unknown,
            },
            verified: true,
        });
        const base64 = keyPem.split("\n")[1] ?? "";
        expect(JSON.stringify(enrolled)).not.toContain(base64);
        expect(await screen.findByRole("heading", { name: "Enroll again" })).toBeVisible();
        expect(within(screen.getByRole("main")).queryByText("Pending")).toBeNull();
        expect(screen.queryByText("research is pending")).toBeNull();
        expect(await screen.findByRole("heading", { name: "Admin" })).toBeVisible();
    });

    it("refuses a key this browser cannot sign with, or the cluster does not take", async () => {
        const p521 = await keyPair({ name: "ECDSA", namedCurve: "P-521" });
        const ed25519 = await keyPair({ name: "Ed25519" });
        withResearch(issued(3, "research"));
        const user = userEvent.setup();
        renderApp("/clusters/3/certificate");

        // No challenge is asked for: msw has no answer for one, so asking would fail the test.
        await user.upload(await screen.findByLabelText("Certificate (PEM)"), pem(CA, "ada.pem"));
        await user.upload(
            screen.getByLabelText("Private key (PKCS#8 PEM)"),
            pem(p521.pem, "ada.key"),
        );
        await user.click(screen.getByRole("button", { name: "Enroll" }));
        expect(await screen.findByText("This key cannot sign here")).toBeVisible();
        expect(screen.getByText(/This browser cannot sign with this key/)).toBeVisible();

        server.use(
            http.post("/api/clusters/:id/certificate/challenge", () =>
                HttpResponse.json(challengeOf(["ES256"]).body, { status: 201 }),
            ),
        );
        await user.upload(
            screen.getByLabelText("Private key (PKCS#8 PEM)"),
            pem(ed25519.pem, "ada.key"),
        );
        await user.click(screen.getByRole("button", { name: "Enroll" }));
        expect(await screen.findByText("research takes no EdDSA signature.")).toBeVisible();
    });

    it("enrolls again once the enrollment expired", async () => {
        const { pem: keyPem } = await keyPair({ name: "Ed25519" });
        const state = withResearch(issued(3, "research"), {
            certificates: {
                3: certificate({ enrolled: true, notAfter: "2026-12-01T12:00:00Z" }),
            },
        });
        server.use(
            http.post("/api/clusters/:id/certificate/challenge", () =>
                HttpResponse.json(challengeOf(ALGORITHMS).body, { status: 201 }),
            ),
            http.put("/api/clusters/:id/certificate", () => {
                state.certificates[3] = certificate({ enrolled: true });
                return HttpResponse.json({ certificate: state.certificates[3] });
            }),
        );
        const user = userEvent.setup();
        renderApp("/clusters/3/certificate");

        expect(await screen.findByText("Your certificate expired")).toBeVisible();
        expect(screen.getByText(/Enroll again to use research\./)).toBeVisible();
        expect(screen.getByText("Enrolled")).toBeVisible();
        await user.upload(screen.getByLabelText("Certificate (PEM)"), pem(CA, "ada.pem"));
        await user.upload(
            screen.getByLabelText("Private key (PKCS#8 PEM)"),
            pem(keyPem, "ada.key"),
        );
        await user.click(screen.getByRole("button", { name: "Enroll again" }));

        expect(await screen.findByText("Enrolled again")).toBeVisible();
        expect(await screen.findByRole("link", { name: "Open research" })).toBeVisible();
        expect(screen.queryByText("Your certificate expired")).toBeNull();
    });
});

describe("a pending cluster", () => {
    it("tells its creator what is left, and sends them to the chain first", async () => {
        withResearch(pending(3, "research"), {
            issuers: { 3: issuer(3, { waiting: waiting() }) },
        });
        const user = userEvent.setup();
        const router = renderApp("/clusters/3/certificate");

        expect(await screen.findByText("research is pending")).toBeVisible();
        expect(screen.getByText(/Only you, who added it, can finish it\./)).toBeVisible();
        expect(screen.getByText("No intermediate CA in force")).toBeVisible();
        await user.click(screen.getByRole("link", { name: "Intermediate CA" }));

        expect(router.state.location.pathname).toBe("/clusters/3/issuer");
        expect(
            await screen.findByRole("heading", { name: "Certificate signing request" }),
        ).toBeVisible();
    });

    it("shows another user only that it is pending", async () => {
        withResearch(pending(3, "research", { createdBy: 1 }));
        renderApp("/clusters/3");

        expect(await screen.findByRole("heading", { name: "research", level: 1 })).toBeVisible();
        expect(within(screen.getByRole("main")).getByText("Pending")).toBeVisible();
        expect(screen.queryByText("research is pending")).toBeNull();
        expect(screen.queryByRole("tab", { name: "Intermediate CA" })).toBeNull();
        expect(screen.queryByRole("button", { name: "Edit" })).toBeNull();
    });

    it("lets its creator change the trust domain until the chain is signed", async () => {
        const state = withResearch(pending(3, "research", { nodes: ["10.1.4.11:7480"] }));
        let sent: unknown = null;
        server.use(
            http.put("/api/clusters/:id", async ({ request }) => {
                sent = await request.json();
                state.details[3] = pending(3, "research", {
                    serverIdentity: "spiffe://pay.example/node/*",
                });
                return HttpResponse.json(state.details[3]);
            }),
        );
        const user = userEvent.setup();
        renderApp("/clusters/3");

        await user.click(await screen.findByRole("button", { name: "Edit" }));
        const dialog = screen.getByRole("dialog");
        expect(within(dialog).getByText(/Saved without a connection check/)).toBeVisible();
        const domain = within(dialog).getByLabelText("Trust domain");
        expect(domain).toHaveValue("corp.example");
        await user.clear(domain);
        await user.type(domain, "pay.example");
        await user.click(within(dialog).getByRole("button", { name: "Save" }));

        expect(await screen.findByText("research saved")).toBeVisible();
        expect(sent).toEqual({
            name: "research",
            mode: "issued",
            nodes: ["10.1.4.11:7480"],
            serverCa: CA,
            serverIdentity: null,
            addressMap: [],
            trustDomain: "pay.example",
        });
        expect(await screen.findByText("spiffe://pay.example/node/*")).toBeVisible();
    });

    it("keeps the trust domain once its chain is signed", async () => {
        withResearch(
            pending(3, "research", { issuer: { ready: true, notAfter: "2027-12-01T00:00:00Z" } }),
        );
        const user = userEvent.setup();
        renderApp("/clusters/3");

        await user.click(await screen.findByRole("button", { name: "Edit" }));
        expect(within(screen.getByRole("dialog")).queryByLabelText("Trust domain")).toBeNull();
    });
});
