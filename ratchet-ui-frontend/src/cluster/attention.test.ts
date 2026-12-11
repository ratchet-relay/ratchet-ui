import { describe, expect, it } from "vitest";
import { topic } from "../test/clusters";
import { attention, countKnown, patternMatches, type Reads } from "./attention";
import type { AclRule, Group, NodeInfo } from "./queries";

function node(id: number, change: Partial<NodeInfo> = {}): NodeInfo {
    return {
        id,
        address: `10.0.4.1${String(id)}:7480`,
        voting: true,
        readOnly: false,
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
        topicCount: 1,
        transferRunning: false,
        txlogBytes: 1024,
        zoneFilter: null,
        ...change,
    };
}

function rule(topic: string, actions: string[] = ["consume"], principal = "spiffe://a"): AclRule {
    return { principal, topic, actions };
}

const SETTINGS = {
    maxFrameBytes: 256 * 1024,
    maxInflightAppends: 1024,
    minVoters: 2,
    maxGroups: 16,
};

/** A healthy three-node cluster with three groups, one led by each node; override what a test needs. */
function reads(change: Partial<Reads> = {}): Reads {
    return {
        nodes: { data: [node(1), node(2), node(3)] },
        groups: { data: [group("a"), group("b", { leader: 2 }), group("c", { leader: 3 })] },
        topics: { data: [topic("orders.created", { maxMessageBytes: 1024 })] },
        acls: { data: { version: 1, view: "all", rules: [rule("orders.*")] } },
        settings: { data: SETTINGS },
        ...change,
    };
}

function keys(r: Reads): string[] {
    return attention("/c/1", r).findings.map((f) => f.key);
}

describe("the server's pattern rule", () => {
    it("takes a trailing * as a prefix and anything else as the name itself", () => {
        expect(patternMatches("orders.*", "orders.eu")).toBe(true);
        expect(patternMatches("orders.*", "order")).toBe(false);
        expect(patternMatches("*", "anything")).toBe(true);
        expect(patternMatches("orders", "orders.eu")).toBe(false);
        expect(patternMatches("orders", "orders")).toBe(true);
    });
});

describe("whether a topic's message count stands", () => {
    const nodes = [node(1), node(2), node(3)];

    it("takes a count above 0 as it is, whoever reads it", () => {
        expect(countKnown(topic("t", { messageCount: 5 }), {})).toBe(true);
    });

    it("takes a 0 only where the group runs on every node, as a node running it says", () => {
        const empty = topic("t", { group: "g", messageCount: 0 });

        expect(countKnown(empty, { groups: [group("g")], nodes })).toBe(true);
        expect(countKnown(empty, { groups: [group("g", { members: [1, 2] })], nodes })).toBe(false);
        const elsewhere = group("g", { hostedByAnsweringNode: false, members: [] });
        expect(countKnown(empty, { groups: [elsewhere], nodes })).toBe(false);
        expect(countKnown(empty, { groups: [group("g")], nodes: [] })).toBe(false);
        expect(countKnown(empty, {})).toBe(false);
    });
});

describe("what needs attention", () => {
    it("finds nothing on a healthy, balanced cluster, and says what it checked", () => {
        const found = attention("/c/1", reads());

        expect(found.findings).toEqual([]);
        expect(found.checked).toEqual(["3 nodes", "3 groups", "1 topic", "1 ACL record"]);
        expect(found.notChecked).toEqual([]);
    });

    it("names the node leading far more than an even share of the data groups", () => {
        const groups = ["a", "b", "c", "d", "e", "f"].map((n) => group(n));
        groups[5] = group("f", { leader: 2 });
        // The cluster group's leader is not counted.
        groups.push(group("cluster", { cluster: true }));
        const found = attention("/c/1", reads({ groups: { data: groups } }));

        expect(found.findings[0]?.text).toBe(
            "10.0.4.11:7480 leads 5 of 6 data groups; an even share is 2",
        );
        expect(found.findings[0]?.to).toBe("/c/1/groups");
    });

    it("warns of leaders on troubled nodes, groups without a leader, and stale reports", () => {
        const nodes = [
            node(1, { health: "unhealthy" }),
            node(2, { healthReportAgeMs: 120_000 }),
            node(3),
        ];
        const groups = [group("a"), group("b", { leader: null }), group("c", { leader: 3 })];

        expect(keys(reads({ nodes: { data: nodes }, groups: { data: groups } }))).toEqual([
            "stale",
            "leaderless",
            "weakLeader",
            "votersDown",
        ]);
    });

    it("names the nodes a group is not open on, or counts the groups when more than one", () => {
        const one = reads({
            groups: { data: [group("a", { membersNotOpen: [2, 3] }), group("b", { leader: 2 })] },
        });
        const found = attention("/c/1", one).findings.find((f) => f.key === "notOpen");
        expect(found?.text).toBe("a is not open on 10.0.4.12:7480, 10.0.4.13:7480");
        expect(found?.to).toBe("/c/1/groups");

        const two = reads({
            groups: {
                data: [
                    group("a", { membersNotOpen: [2] }),
                    group("b", { leader: 2, membersNotOpen: [3] }),
                ],
            },
        });
        expect(attention("/c/1", two).findings.find((f) => f.key === "notOpen")?.text).toBe(
            "2 groups are not open on some of their members",
        );
    });

    it("warns of a group with too few voters, or a cluster with too few voting nodes", () => {
        const thin = reads({ groups: { data: [group("a", { voters: [1, 2] })] } });
        expect(attention("/c/1", thin).findings[0]?.text).toBe(
            "a has 2 voters; a group needs 3 to keep working if one fails",
        );

        const small = reads({ nodes: { data: [node(1)] }, groups: { data: [group("a")] } });
        expect(attention("/c/1", small).findings.map((f) => f.text)).toEqual([
            "With 1 voting node, no group keeps working if one fails",
        ]);
    });

    it("warns near the group limit", () => {
        const settings = { data: { ...SETTINGS, maxGroups: 3 } };

        expect(keys(reads({ settings }))).toEqual(["groupLimit"]);
    });

    it("lists topics empty, kept forever or without records of their own, whatever their max message size", () => {
        const topics = [
            topic("orders.big", { maxMessageBytes: 1024 * 1024 }),
            topic("orders.idle", { maxMessageBytes: 1024, messageCount: 0 }),
            topic("audit.log", { maxMessageBytes: 1024, retentionMs: -1, messageCount: 7 }),
        ];
        // The topics' group runs on every node, so their counts stand, 0 included.
        const groups = { data: [group("a"), group("b", { leader: 2 }), group("default")] };
        const found = attention("/c/1", reads({ topics: { data: topics }, groups })).findings;

        // A message larger than the max frame goes in several frames: nothing to report.
        expect(found.map((f) => [f.text, f.to])).toEqual([
            ["1 topic keeps messages forever (7 messages so far)", "/c/1/topics?check=forever"],
            ["1 topic holds no messages", "/c/1/topics?check=empty"],
            [
                "1 topic has no ACL records of its own: only principals with rights on * can use it",
                "/c/1/topics?check=noRecords",
            ],
        ]);
    });

    it("leaves a 0 out where the answering node may not run the topic's group, and says so", () => {
        const topics = [
            topic("orders.idle", { messageCount: 0 }),
            topic("audit.log", { retentionMs: -1, messageCount: 0 }),
        ];
        // The default group runs on nodes 1 and 2 only: a node 3 that answered would list 0.
        const partial = { data: [group("default", { members: [1, 2], voters: [1, 2] })] };
        const result = attention("/c/1", reads({ topics: { data: topics }, groups: partial }));

        expect(result.findings.map((f) => f.key)).not.toContain("empty");
        expect(result.findings.find((f) => f.key === "forever")?.text).toBe(
            "1 topic keeps messages forever",
        );
        expect(result.notChecked).toContain(
            "Empty topics: 2 topics read as 0 from a node that may not run their groups.",
        );

        // Without the groups (no monitor on *), no 0 stands.
        const blind = attention(
            "/c/1",
            reads({ topics: { data: topics.slice(0, 1) }, groups: { missing: "No rights." } }),
        );
        expect(blind.findings.map((f) => f.key)).not.toContain("empty");
        expect(blind.notChecked).toContain(
            "Empty topics: 1 topic reads as 0 from a node that may not run its group.",
        );
    });

    it("checks leaders and voters only of groups the answering node runs", () => {
        // From a node that does not run it, a group comes with no leader and no members.
        const elsewhere = group("x", {
            hostedByAnsweringNode: false,
            leader: null,
            voters: [],
            members: [],
            txlogBytes: 0,
        });
        const result = attention(
            "/c/1",
            reads({ groups: { data: [group("a"), group("b", { leader: 2 }), elsewhere] } }),
        );

        expect(result.findings).toEqual([]);
        expect(result.notChecked).toContain(
            "Leaders and voters of 1 group: the node that answered does not run it.",
        );
    });

    it("lists records matching no topic and more than one admin on *", () => {
        const rules = [
            rule("orders.*"),
            rule("billing.*"),
            rule("*", ["admin"], "spiffe://ops"),
            rule("*", ["admin"], "spiffe://sre"),
        ];
        const found = attention(
            "/c/1",
            reads({ acls: { data: { version: 1, view: "all", rules } } }),
        );

        expect(found.findings.map((f) => f.text)).toEqual([
            "1 ACL record matches no topic",
            "2 principals are admin on *",
        ]);
    });

    it("says what it could not check and why, and what was empty", () => {
        const found = attention(
            "/c/1",
            reads({
                topics: { missing: "No rights." },
                acls: { data: { version: 1, view: "own", rules: [] } },
                settings: { missing: "No monitor." },
            }),
        );

        expect(found.notChecked).toEqual(["Topics: No rights.", "The group limit: No monitor."]);
        expect(found.empty).toEqual(["No ACL records."]);
        expect(found.checked).toEqual(["3 nodes", "3 groups"]);
    });

    it("leaves the record checks out without the whole table", () => {
        const acls = { data: { version: 1, view: "own", rules: [rule("billing.*")] } };
        const found = attention("/c/1", reads({ acls }));

        expect(found.findings).toEqual([]);
        expect(found.notChecked).toEqual([
            "Topics without records, and records that match no topic: they need the whole ACL table (admin on *).",
        ]);
    });
});
