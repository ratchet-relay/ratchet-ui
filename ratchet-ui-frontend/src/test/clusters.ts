import { screen, within } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import type { InstallMode } from "../api/values";
import type { Me, Topic } from "../cluster/queries";
import type { Certificate, ClusterDetail, ClusterItem, Issuer } from "../clusters/queries";
import type { Session } from "../session/boot";
import { session } from "./fixtures";
import { problem, server } from "./server";

/** A PEM certificate as the pages check one: only its markers count. */
export const CA = "-----BEGIN CERTIFICATE-----\nMIIB\n-----END CERTIFICATE-----\n";

/** A PEM private key as the pages check one. */
export const KEY = "-----BEGIN PRIVATE KEY-----\nMIIE\n-----END PRIVATE KEY-----\n";

/** A PEM file to upload. */
export function pem(text: string, name: string) {
    return new File([text], name, { type: "application/x-pem-file" });
}

/** A cluster of the list: uploaded, active, the user with no certificate there. */
export function item(id: number, name: string, change: Partial<ClusterItem> = {}): ClusterItem {
    return {
        id,
        name,
        mode: "uploaded",
        state: "active",
        trustDomain: "corp.example",
        addedBy: "Ana Ruiz",
        addedAt: "2026-11-02T10:00:00Z",
        issuer: null,
        certificate: null,
        ...change,
    };
}

/** A cluster as the UI stores it: uploaded and active. */
export function detail(
    id: number,
    name: string,
    change: Partial<ClusterDetail> = {},
): ClusterDetail {
    return {
        id,
        name,
        mode: "uploaded",
        state: "active",
        issuer: null,
        nodes: ["10.1.4.11:7480"],
        serverCa: CA,
        serverIdentity: "spiffe://corp.example/node/*",
        addressMap: [],
        createdBy: 1,
        createdAt: "2026-11-02T10:00:00Z",
        updatedAt: "2026-11-03T10:00:00Z",
        ...change,
    };
}

/** The user's certificate for a cluster: uploaded, valid for long, not admin there. */
export function certificate(change: Partial<Certificate> = {}): Certificate {
    return {
        spiffeId: "spiffe://corp.example/user/ada",
        subject: "CN=ada",
        issuer: "CN=corp-users-ca",
        serialNumber: "5A:1F",
        fingerprintSha256: "9C:21",
        keyAlgorithm: "EC P-256",
        notBefore: "2025-12-01T00:00:00Z",
        notAfter: "2099-03-14T00:00:00Z",
        chainLength: 2,
        adminAll: false,
        enrolled: false,
        uploadedAt: "2025-12-01T10:00:00Z",
        rightsCheckedAt: null,
        ...change,
    };
}

/** What the fake backend holds; a test changes it as its calls would. */
export interface Backend {
    user: Session;
    mode: InstallMode;
    clusters: ClusterItem[];
    details: Record<number, ClusterDetail>;
    certificates: Record<number, Certificate>;
    issuers: Record<number, Issuer>;
    keyStores: string[];
}

/** The backend after setup, signed in as `user`, with the clusters it lists. */
export function backend(user: Session, clusters: ClusterItem[] = [], mode: InstallMode = "done") {
    const state: Backend = {
        user,
        mode,
        clusters,
        details: {},
        certificates: {},
        issuers: {},
        keyStores: ["database"],
    };
    server.use(
        http.get("/api/setup", () =>
            HttpResponse.json({ mode: state.mode, steps: [], next: null }),
        ),
        http.get("/api/recovery", () => HttpResponse.json({ running: false })),
        http.get("/api/session", () => HttpResponse.json(state.user)),
        http.get("/api/clusters", () => HttpResponse.json(state.clusters)),
        http.get("/api/clusters/issuer-key-stores", () =>
            HttpResponse.json({ keyStores: state.keyStores }),
        ),
        http.get("/api/clusters/:id", ({ params }) => found(state.details, params.id)),
        http.get("/api/clusters/:id/certificate", ({ params }) =>
            found(state.certificates, params.id),
        ),
        http.get("/api/clusters/:id/issuer", ({ params }) => found(state.issuers, params.id)),
    );
    return state;
}

/** The entry of an id, or the backend's 404. */
function found<T extends object>(entries: Record<number, T>, id: unknown) {
    const entry = entries[Number(id)];
    return entry === undefined
        ? problem({ status: 404, title: "Not Found", reason: "notFound" })
        : HttpResponse.json(entry);
}

/** The principal of the user's certificate in the cluster tests. */
export const PRINCIPAL = "spiffe://corp.example/user/ana.ruiz";

/** `/me` of admin on `*`; override what a test needs. */
export function rights(change: Partial<Me> = {}): Me {
    return {
        clusterId: 1,
        principal: PRINCIPAL,
        rightsKnown: true,
        admin: true,
        monitor: true,
        topicAdmin: ["*"],
        publish: ["*"],
        consume: ["*"],
        rules: [{ principal: PRINCIPAL, topic: "*", actions: ["admin"] }],
        tableVersion: 87,
        checkedAt: "2026-12-10T14:31:00Z",
        can: {
            nodes: true,
            health: true,
            groups: true,
            settings: true,
            changeSettings: true,
            membership: true,
            transferLeader: true,
            transactions: true,
            acls: "all",
            topicAdmin: ["*"],
            publish: ["*"],
            consume: ["*"],
        },
        ...change,
    };
}

/** `/me` of a certificate no rule names. */
export function noRights(): Me {
    return rights({
        admin: false,
        monitor: false,
        topicAdmin: [],
        publish: [],
        consume: [],
        rules: [],
        can: {
            nodes: false,
            health: false,
            groups: false,
            settings: false,
            changeSettings: false,
            membership: false,
            transferLeader: false,
            transactions: false,
            acls: "own",
            topicAdmin: [],
            publish: [],
            consume: [],
        },
    });
}

/** A cluster entry's part for a usable certificate of {@link PRINCIPAL}. */
export const CONNECTED = {
    certificate: { spiffeId: PRINCIPAL, notAfter: "2027-03-14T12:00:00Z", expired: false },
};

/**
 * prod-eu, connected, answering `/me` with `answer` (with `refreshed` when asked to read them
 * again) and its ACL records, which every certificate may list, with none of its own (the
 * Overview counts them), and no groups or nodes unless a test answers them; counts the `/me` calls.
 */
export function connected(answer: Me, refreshed: Me = answer) {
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
        http.get("/api/clusters/1/acls", () =>
            HttpResponse.json({ version: 87, view: "own", rules: [] }),
        ),
        // The Topics pages read the groups and nodes to tell whether a topic's 0 stands.
        http.get("/api/clusters/1/groups", () => HttpResponse.json({ groups: [] })),
        http.get("/api/clusters/1/nodes", () => HttpResponse.json({ nodes: [] })),
    );
    return calls;
}

/** The region (a card or a table) named `name`. */
export function card(name: string) {
    return within(screen.getByRole("region", { name }));
}

/** The region named `name`, once it shows. */
export async function findCard(name: string) {
    return within(await screen.findByRole("region", { name }));
}

/** The table row holding `text`. */
export function rowOf(scope: ReturnType<typeof card>, text: string) {
    const found = scope.getByText(text).closest("tr");

    if (found === null) {
        throw new Error(`no row for ${text}`);
    }

    return within(found);
}

/** A day in milliseconds. */
export const DAY = 24 * 60 * 60 * 1000;

/** A topic as the cluster lists it, its admin able to do everything; override what a test needs. */
export function topic(name: string, change: Partial<Topic> = {}): Topic {
    return {
        name,
        id: 1042,
        group: "default",
        partitions: 12,
        maxMessageBytes: 1024 * 1024,
        segmentBytes: 64 * 1024 * 1024,
        retentionMs: 7 * DAY,
        messageCount: 18402331,
        encrypted: false,
        settingsVersion: 14,
        extensionVersion: 3,
        extensions: ["protobuf"],
        can: { admin: true, publish: true, consume: true },
        ...change,
    };
}
