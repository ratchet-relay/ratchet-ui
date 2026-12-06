package com.ratchetrelay.ui.model.acl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Rights worked out from an ACL table (backend.md section 7). */
public class RightsTest {

    private static final String ANN = "spiffe://example.org/user/ann";
    private static final Instant NOW = Instant.parse("2026-12-05T11:00:00Z");

    private static AclRuleEntry rule(String principal, String topic, String... actions) {
        return new AclRuleEntry(principal, topic, List.of(actions));
    }

    @Test
    void adminOnEverything() {
        Rights r =
                Rights.fromRules(
                        1,
                        ANN,
                        17,
                        List.of(
                                rule(
                                        "spiffe://example.org/user/*",
                                        "*",
                                        "publish",
                                        "consume",
                                        "admin",
                                        "monitor"),
                                rule("spiffe://example.org/other", "x", "publish")),
                        NOW);
        assertTrue(r.rightsKnown());
        assertTrue(r.admin());
        assertTrue(r.monitor());
        assertEquals(List.of("*"), r.topicAdmin());
        assertEquals(List.of("*"), r.publish());
        assertEquals(List.of("*"), r.consume());
        assertEquals(1, r.rules().size(), "own rules only");
        assertEquals(17L, r.tableVersion().orElseThrow());
        assertFalse(r.bootstrapOnly());
    }

    @Test
    void topicAdminPublisherAndMonitor() {
        Rights r =
                Rights.fromRules(
                        1,
                        ANN,
                        3,
                        List.of(
                                rule(ANN, "orders.*", "admin", "publish", "consume"),
                                rule("spiffe://example.org/user/*", "audit", "publish"),
                                rule(ANN, "*", "monitor"),
                                rule("spiffe://example.org/bob", "orders.eu", "consume")),
                        NOW);
        assertFalse(r.admin());
        assertTrue(r.monitor());
        assertEquals(List.of("orders.*"), r.topicAdmin());
        assertEquals(List.of("audit", "orders.*"), r.publish());
        assertEquals(List.of("orders.*"), r.consume());
        assertEquals(3, r.rules().size());
        assertFalse(r.bootstrapOnly(), "bob's rule is inside the topic-admin scope");
    }

    @Test
    void adminOnATopicIsNotMonitor() {
        Rights r = Rights.fromRules(1, ANN, 1, List.of(rule(ANN, "orders.*", "admin")), NOW);
        assertFalse(r.monitor());
        assertFalse(r.admin());
    }

    @Test
    void otherPrincipalsIgnored() {
        Rights r =
                Rights.fromRules(
                        1,
                        ANN,
                        1,
                        List.of(rule("spiffe://example.org/user/annie", "*", "admin")),
                        NOW);
        assertFalse(r.admin());
        assertTrue(r.rules().isEmpty());
        assertTrue(r.publish().isEmpty());
    }

    @Test
    void bootstrapOnly() {
        Rights r =
                Rights.fromRules(
                        1,
                        ANN,
                        1,
                        List.of(rule("spiffe://example.org/bob", "billing", "consume")),
                        NOW);
        assertFalse(r.admin());
        assertTrue(r.bootstrapOnly(), "a rule of another principal outside any own scope");
    }

    @Test
    void unknownOnAnOldServer() {
        Rights r = Rights.unknown(1, ANN, NOW);
        assertFalse(r.rightsKnown());
        assertFalse(r.admin());
        assertTrue(r.rules().isEmpty());
        assertTrue(r.tableVersion().isEmpty());
        assertEquals(5, r.forCluster(5).clusterId());
    }

    private static Rights of(String principal, AclRuleEntry... rules) {
        return Rights.fromRules(1, principal, 1, List.of(rules), NOW);
    }

    @Test
    void lostAgainstAnEarlierReading() {
        Rights full =
                of(
                        ANN,
                        rule(ANN, "*", "monitor"),
                        rule(ANN, "orders.*", "admin", "publish", "consume"));
        assertFalse(full.lostAgainst(full), "the same");
        assertFalse(
                of(
                                ANN,
                                rule(ANN, "*", "monitor"),
                                rule(ANN, "orders.*", "admin", "publish", "consume"),
                                rule(ANN, "audit", "publish"))
                        .lostAgainst(full),
                "a gain is no loss");
        assertTrue(
                of(ANN, rule(ANN, "orders.*", "admin", "publish", "consume")).lostAgainst(full),
                "monitor gone");
        assertTrue(
                of(ANN, rule(ANN, "*", "monitor"), rule(ANN, "orders.*", "publish", "consume"))
                        .lostAgainst(full),
                "topic admin gone");
        assertTrue(
                of(
                                ANN,
                                rule(ANN, "*", "monitor"),
                                rule(ANN, "orders.*", "admin", "consume"),
                                rule(ANN, "orders.eu.*", "publish"))
                        .lostAgainst(full),
                "publish narrowed");
        assertTrue(
                of(ANN, rule(ANN, "*", "monitor"), rule(ANN, "orders.*", "admin", "publish"))
                        .lostAgainst(full),
                "consume gone");
        assertTrue(Rights.unknown(1, ANN, NOW).lostAgainst(full), "rights no longer known");
        assertFalse(full.lostAgainst(Rights.unknown(1, ANN, NOW)), "known again");

        Rights admin = of(ANN, rule(ANN, "*", "admin"));
        assertTrue(of(ANN, rule(ANN, "orders.*", "admin")).lostAgainst(admin), "admin on * gone");
        assertFalse(
                of("spiffe://example.org/user/bob").lostAgainst(full),
                "another principal is not compared");
    }
}
