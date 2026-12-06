package com.ratchetrelay.ui.model.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public class AllowedDomainsTest {

    @Test
    void emptyAllowsAny() {
        assertTrue(AllowedDomains.of(List.of()).allowsAny());
        assertTrue(AllowedDomains.of(List.of(" ", "")).admits("a@anything.org"));
        assertTrue(AllowedDomains.parse("").allowsAny());
    }

    @Test
    void normalizedSortedAndDeduplicated() {
        AllowedDomains d =
                AllowedDomains.of(
                        List.of(" Example.COM ", "@eu.example.com", "example.com", "bücher.de"));
        assertEquals(List.of("eu.example.com", "example.com", "xn--bcher-kva.de"), d.domains());
        assertEquals("eu.example.com,example.com,xn--bcher-kva.de", d.format());
        assertEquals(d, AllowedDomains.parse(d.format()));
    }

    @Test
    void exactMatchIgnoringCase() {
        AllowedDomains d = AllowedDomains.of(List.of("example.com", "bücher.de"));
        assertTrue(d.admits("Ann@EXAMPLE.com"));
        assertTrue(d.admits("x@xn--bcher-kva.de"));
        assertTrue(d.admits("x@BÜCHER.de"));
        assertFalse(d.admits("ann@eu.example.com"), "no subdomains");
        assertFalse(d.admits("ann@example.com.evil.org"));
        assertFalse(d.admits("ann@notexample.com"));
        assertFalse(d.admits("example.com"), "no @");
        assertFalse(d.admits("ann@"));
        assertFalse(d.admits(null));
    }

    @Test
    void theLastAtCounts() {
        assertFalse(AllowedDomains.of(List.of("example.com")).admits("\"x@example.com\"@evil.org"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "com",
                "*.example.com",
                "exa mple.com",
                "-a.com",
                "a-.com",
                "a..com",
                "a.com.",
                "user@example.com"
            })
    void notDomains(String value) {
        assertThrows(IllegalArgumentException.class, () -> AllowedDomains.of(List.of(value)));
    }

    @Test
    void atMostAHundred() {
        List<String> many = new java.util.ArrayList<>();

        for (int i = 0; i < 101; i++) {
            many.add("d" + i + ".example.com");
        }

        assertThrows(IllegalArgumentException.class, () -> AllowedDomains.of(many));
        assertEquals(100, AllowedDomains.of(many.subList(0, 100)).domains().size());
        assertTrue(AllowedDomains.of(Collections.singletonList(null)).allowsAny());
    }
}
