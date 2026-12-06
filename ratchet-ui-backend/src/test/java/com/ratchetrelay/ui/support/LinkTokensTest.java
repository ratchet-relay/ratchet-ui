package com.ratchetrelay.ui.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.SecureRandom;
import org.junit.jupiter.api.Test;

public class LinkTokensTest {

    @Test
    void tokensAreLongRandomAndStoredAsHashes() {
        SecureRandom random = new SecureRandom();
        String a = LinkTokens.newToken(random);
        assertEquals(22, a.length());
        assertTrue(a.matches("[A-Za-z0-9_-]+"), a);
        assertNotEquals(a, LinkTokens.newToken(random));
        String hash = LinkTokens.hash(a);
        assertEquals(64, hash.length());
        assertEquals(hash, LinkTokens.hash(" " + a + " "));
        assertNotEquals(hash, LinkTokens.hash(null));
    }

    @Test
    void mailAddresses() {
        assertEquals(
                "alice@example.com",
                LocalAccountRules.mailAddress(" Alice@Example.COM ").orElseThrow());
        assertTrue(LocalAccountRules.mailAddress(null).isEmpty());
        assertTrue(LocalAccountRules.mailAddress("alice").isEmpty());
        assertTrue(
                LocalAccountRules.mailAddress("alice@localhost").isEmpty(), "a domain with a dot");
        assertTrue(
                LocalAccountRules.mailAddress("Alice <alice@example.com>").isEmpty(), "no names");
        assertTrue(LocalAccountRules.mailAddress("a b@example.com").isEmpty());
        assertTrue(LocalAccountRules.mailAddress("a@example.com, b@example.com").isEmpty());
    }
}
