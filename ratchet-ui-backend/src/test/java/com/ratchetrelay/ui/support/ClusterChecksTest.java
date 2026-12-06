package com.ratchetrelay.ui.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.TestCertificates;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.cluster.AddressMapping;
import com.ratchetrelay.ui.model.cluster.ClusterDefinition;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The checks of a cluster definition. */
public class ClusterChecksTest {

    private static final TestCertificates.Made CA =
            TestCertificates.ec("spiffe://example.org/ca").signedByCa().make();

    private static ClusterDefinition.Builder valid() {
        return ClusterDefinition.builder()
                .name("  prod ")
                .nodes(List.of("rr1.example.org:7443", "[::1]:7443"))
                .serverCa(TestCertificates.pem(List.of(CA.chain().get(1))))
                .addressMap(List.of(new AddressMapping("10.0.0.5:7443", "rr1.example.org:7443")));
    }

    @Test
    void validIsNormalized() {
        ClusterDefinition d = ClusterChecks.check(valid().build());
        assertEquals("prod", d.name());
        assertEquals(List.of("rr1.example.org:7443", "[::1]:7443"), d.nodes());
        assertTrue(d.serverIdentity().isEmpty());
        assertEquals(
                "spiffe://example.org/node/*",
                ClusterChecks.identityFor("spiffe://example.org/user/ann"));
        assertEquals(64, ClusterChecks.caFingerprints(d.serverCa()).length());
    }

    @Test
    void refusals() {
        invalid("name", valid().name(" "));
        invalid("name", valid().name("x".repeat(101)));
        invalid("nodes", valid().nodes(List.of()));
        invalid("nodes", valid().nodes(List.of("no-port")));
        invalid("twice", valid().nodes(List.of("a:1", "a:1")));
        List<String> many = new ArrayList<>();

        for (int i = 0; i < 17; i++) {
            many.add("n" + i + ":1");
        }

        invalid("1 to 16", valid().nodes(many));
        invalid("not a CA", valid().serverCa(TestCertificates.pem(List.of(CA.chain().get(0)))));
        invalid("no PEM certificate", valid().serverCa("nothing"));
        invalid("'*' may only end", valid().serverIdentity("spiffe://example.org/*/x"));
        invalid("trust domain and a path", valid().serverIdentity("spiffe://example.org"));
        invalid("SPIFFE", valid().serverIdentity("https://example.org/node/*"));
        invalid(
                "mapped twice",
                valid().addressMap(
                                List.of(
                                        new AddressMapping("a:1", "b:1"),
                                        new AddressMapping("a:1", "c:1"))));
        assertEquals(
                "spiffe://example.org/node/*",
                ClusterChecks.check(valid().serverIdentity("spiffe://example.org/node/*").build())
                        .serverIdentity()
                        .orElseThrow());
    }

    private static void invalid(String text, ClusterDefinition.Builder b) {
        RefusedException e =
                assertThrows(RefusedException.class, () -> ClusterChecks.check(b.build()));
        assertEquals(RefusedException.Reason.INVALID, e.reason());
        assertTrue(e.getMessage().contains(text), e.getMessage());
    }
}
