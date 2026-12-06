package com.ratchetrelay.ui.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.TestCertificates;
import org.junit.jupiter.api.Test;

/** The server's rule for a client principal. */
public class SpiffeIdsTest {

    @Test
    void rule() {
        assertTrue(SpiffeIds.isPrincipal("spiffe://example.org/user/ann"));
        assertFalse(SpiffeIds.isPrincipal("spiffe://"), "nothing after the scheme");
        assertFalse(SpiffeIds.isPrincipal("https://example.org/user/ann"));
        assertFalse(SpiffeIds.isPrincipal("spiffe://example.org/node/n1"), "a node's identity");
        assertTrue(SpiffeIds.isPrincipal("spiffe://example.org/nodes/n1"));
        assertFalse(SpiffeIds.isPrincipal("spiffe://example.org/user/a b"), "a space");
        assertFalse(SpiffeIds.isPrincipal("spiffe://example.org/user/é"), "not ASCII");
        String longest = "spiffe://example.org/" + "a".repeat(2048 - 21);
        assertTrue(SpiffeIds.isPrincipal(longest));
        assertFalse(SpiffeIds.isPrincipal(longest + "a"), "2049 bytes");
        assertEquals("example.org", SpiffeIds.trustDomain("spiffe://example.org/user/ann"));
    }

    @Test
    void firstUriThatPasses() {
        TestCertificates.Made m =
                TestCertificates.ec(null)
                        .san(
                                "uri:spiffe://example.org/node/n1,dns:ann.example.org,uri:spiffe://example.org/user/ann,"
                                        + "uri:spiffe://example.org/user/second")
                        .make();
        assertEquals(
                "spiffe://example.org/user/ann",
                SpiffeIds.principal(m.chain().get(0)).orElseThrow());
        assertTrue(
                SpiffeIds.principal(
                                TestCertificates.ec(null)
                                        .san("dns:ann.example.org")
                                        .make()
                                        .chain()
                                        .get(0))
                        .isEmpty());
    }
}
