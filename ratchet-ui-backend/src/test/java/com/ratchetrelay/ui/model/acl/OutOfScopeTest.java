package com.ratchetrelay.ui.model.acl;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

/**
 * The first row of an ACL change out of a topic admin's scope (u4.md section 3), against the
 * server's cover cases: a pattern covers a narrower prefix and the names under it, never {@code *}
 * or a wider prefix.
 */
public class OutOfScopeTest {

    private static final String ANN = "spiffe://example.org/user/ann";
    private static final String BOB = "spiffe://example.org/svc/bob";
    private static final Instant NOW = Instant.parse("2026-12-05T11:00:00Z");

    private static Rights rights(AclRuleEntry... rules) {
        return Rights.fromRules(1, ANN, 3, List.of(rules), NOW);
    }

    private static AclRuleEntry rule(String topic, String... actions) {
        return new AclRuleEntry(ANN, topic, List.of(actions));
    }

    private static OptionalInt first(Rights r, String... grantTopics) {
        AclEdit.Builder b = AclEdit.builder(3);

        for (String t : grantTopics) {
            b.grant(BOB, t, List.of("consume"));
        }

        return r.firstOutOfScope(b.build());
    }

    @Test
    void aFullAdminHasNoRowOutOfScope() {
        Rights admin = rights(rule("*", "admin"));
        assertEquals(OptionalInt.empty(), first(admin, "*", "billing", "orders.*"));
    }

    @Test
    void theServersCoverCases() {
        Rights orders = rights(rule("orders.*", "admin"), rule("audit", "admin"));
        assertEquals(OptionalInt.empty(), first(orders, "orders.eu", "orders.eu.*", "orders.*"));
        assertEquals(OptionalInt.empty(), first(orders, "audit"));
        assertEquals(OptionalInt.of(1), first(orders, "orders.eu", "*"), "never *");
        assertEquals(OptionalInt.of(0), first(orders, "order*"), "never a wider prefix");
        assertEquals(OptionalInt.of(0), first(orders, "orders"), "orders is not under orders.*");
        assertEquals(OptionalInt.of(0), first(orders, "audit.*"), "an exact name covers no prefix");
        assertEquals(OptionalInt.of(2), first(orders, "orders.a", "orders.b", "billing"));
    }

    @Test
    void consumeAloneScopesNothing() {
        Rights reader = rights(rule("orders.*", "consume"));
        assertEquals(OptionalInt.of(0), first(reader, "orders.eu"));
    }

    @Test
    void revokesCountAsGrantsDo() {
        Rights orders = rights(rule("orders.*", "admin"));
        AclEdit edit =
                AclEdit.builder(3)
                        .grant(BOB, "orders.eu", List.of("consume"))
                        .revoke(BOB, "billing", List.of("publish"))
                        .build();
        assertEquals(OptionalInt.of(1), orders.firstOutOfScope(edit));
    }

    @Test
    void aRemovalIsNamedWhenEveryGrantIsInScope() {
        Rights orders = rights(rule("orders.*", "admin"));
        AclEdit edit =
                AclEdit.builder(3)
                        .removePrincipal(BOB)
                        .grant(BOB, "orders.eu", List.of("consume"))
                        .build();
        assertEquals(1, edit.rows().indexOf(edit.rows().get(1)));
        assertEquals(AclEdit.Op.REMOVE_PRINCIPAL, edit.rows().get(1).op(), "grants come first");
        assertEquals(OptionalInt.of(1), orders.firstOutOfScope(edit));

        AclEdit both =
                AclEdit.builder(3)
                        .removePrincipal(BOB)
                        .grant(BOB, "billing", List.of("consume"))
                        .build();
        assertEquals(OptionalInt.of(0), orders.firstOutOfScope(both), "a grant out of scope first");
    }

    @Test
    void rightsUnknownNameTheFirstRow() {
        Rights unknown = Rights.unknown(1, ANN, NOW);
        assertEquals(OptionalInt.of(0), first(unknown, "orders.eu"));
    }
}
