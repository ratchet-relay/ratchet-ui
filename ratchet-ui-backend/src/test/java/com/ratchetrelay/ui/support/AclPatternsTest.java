package com.ratchetrelay.ui.support;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The server's pattern rule: its own cases ({@code tests/format/test_acl_payload.c}), one for one.
 */
public class AclPatternsTest {

    @Test
    void match() {
        assertTrue(AclPatterns.matches("orders", "orders"));
        assertFalse(AclPatterns.matches("orders", "orders2"));
        assertFalse(AclPatterns.matches("orders", "order"));
        assertTrue(AclPatterns.matches("*", "anything"));
        assertTrue(AclPatterns.matches("*", "*"));
        assertTrue(AclPatterns.matches("orders.*", "orders.v1"));
        assertTrue(AclPatterns.matches("orders.*", "orders."));
        assertFalse(AclPatterns.matches("orders.*", "orders"));
        assertFalse(AclPatterns.matches("orders.*", "order"));
        assertFalse(AclPatterns.matches("orders.*", "*"));
        assertFalse(AclPatterns.matches("spiffe://org/pay*", "spiffe://org/other"));
    }

    @Test
    void covers() {
        assertTrue(AclPatterns.covers("orders.*", "orders.eu.*"));
        assertTrue(AclPatterns.covers("orders.*", "orders.eu"));
        assertTrue(AclPatterns.covers("orders.*", "orders.*"));
        assertFalse(AclPatterns.covers("orders.*", "orders*"));
        assertFalse(AclPatterns.covers("orders.*", "orders"));
        assertFalse(AclPatterns.covers("orders.*", "*"));
        assertTrue(AclPatterns.covers("*", "*"));
        assertTrue(AclPatterns.covers("*", "orders.*"));
        assertTrue(AclPatterns.covers("orders", "orders"));
        assertFalse(AclPatterns.covers("orders", "orders.eu"));
        assertFalse(AclPatterns.covers("orders", "orders*"));
        assertFalse(AclPatterns.covers("orders.eu.*", "orders.*"));
    }
}
