package com.ratchetrelay.ui.model.acl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What {@code /me}'s {@code can} and a topic's {@code can} say (u4.md section 3). */
public class CapabilitiesTest {

    private static final String ANN = "spiffe://example.org/user/ann";
    private static final Instant NOW = Instant.parse("2026-12-05T11:00:00Z");

    private static AclRuleEntry rule(String principal, String topic, String... actions) {
        return new AclRuleEntry(principal, topic, List.of(actions));
    }

    private static Rights rights(AclRuleEntry... rules) {
        return Rights.fromRules(1, ANN, 3, List.of(rules), NOW);
    }

    @Test
    void fullAdmin() {
        Rights r = rights(rule(ANN, "*", "admin", "monitor", "publish", "consume"));
        Capabilities c = r.can();
        assertTrue(c.nodes() && c.health() && c.groups() && c.settings());
        assertTrue(c.changeSettings() && c.membership() && c.transferLeader() && c.transactions());
        assertEquals(AclScope.ALL, c.acls());
        assertEquals(new TopicCan(true, true, true), r.canOn("anything"));
    }

    @Test
    void adminAloneGivesNeitherPublishNorConsume() {
        Rights r = rights(rule(ANN, "*", "admin"));
        assertTrue(r.can().membership());
        assertTrue(r.can().nodes(), "admin on * reads what monitor reads");
        assertEquals(List.of(), r.publish(), "as on the server: each action is its own");
        assertEquals(new TopicCan(true, false, false), r.canOn("orders"));
    }

    @Test
    void monitorOnly() {
        Capabilities c = rights(rule(ANN, "*", "monitor")).can();
        assertTrue(c.nodes() && c.settings());
        assertFalse(c.changeSettings() || c.membership() || c.transferLeader());
        assertEquals(AclScope.OWN, c.acls());
    }

    @Test
    void topicAdminAndPublisher() {
        Rights r =
                rights(
                        rule(ANN, "orders.*", "admin", "consume"),
                        rule("spiffe://example.org/user/*", "audit", "publish"));
        Capabilities c = r.can();
        assertFalse(c.nodes(), "admin on a topic is not monitor");
        assertFalse(c.membership());
        assertEquals(AclScope.SCOPED, c.acls());
        assertEquals(List.of("orders.*"), c.topicAdmin());
        assertEquals(new TopicCan(true, false, true), r.canOn("orders.eu"));
        assertEquals(new TopicCan(false, true, false), r.canOn("audit"));
        assertEquals(new TopicCan(false, false, false), r.canOn("audit.x"), "exact pattern");
        assertEquals(new TopicCan(false, false, false), r.canOn("orders"), "orders.* is a prefix");
    }

    @Test
    void unknownRightsAllowNothing() {
        Rights r = Rights.unknown(1, ANN, NOW);
        assertEquals(Capabilities.builder().build(), r.can());
        assertEquals(AclScope.OWN, r.can().acls());
        assertEquals(new TopicCan(false, false, false), r.canOn("orders"));
    }

    @Test
    void sameRights() {
        Rights a = rights(rule(ANN, "orders.*", "publish"));
        Rights later =
                Rights.fromRules(
                        1, ANN, 9, List.of(rule(ANN, "orders.*", "publish")), NOW.plusSeconds(60));
        assertTrue(a.sameRightsAs(later), "version and time do not count");
        assertFalse(a.sameRightsAs(rights(rule(ANN, "orders.*", "consume"))));
        assertFalse(a.sameRightsAs(Rights.unknown(1, ANN, NOW)));
    }
}
