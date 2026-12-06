package com.ratchetrelay.ui.security.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.FakeOidcProvider;
import com.ratchetrelay.ui.exception.OidcDiscoveryException;
import com.ratchetrelay.ui.model.auth.OidcProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public class OidcDiscoveryImplTest {

    @Test
    void readsTheDocumentAndKeepsIt() {
        try (FakeOidcProvider fake = FakeOidcProvider.start()) {
            OidcDiscoveryImpl discovery = new OidcDiscoveryImpl();
            OidcProvider p = discovery.discover(fake.issuer());
            assertEquals(fake.issuer(), p.issuer());
            assertEquals(fake.issuer() + "/authorize", p.authorizationEndpoint().toString());
            assertEquals(fake.issuer() + "/token", p.tokenEndpoint().toString());
            assertEquals(fake.issuer() + "/jwks", p.jwksUri().toString());
            assertEquals(
                    fake.issuer() + "/userinfo", p.userInfoEndpoint().orElseThrow().toString());
            discovery.cached(fake.issuer());
            assertEquals(1, fake.discoveryReads(), "cached");
            discovery.discover(fake.issuer());
            assertEquals(2, fake.discoveryReads(), "discover reads again");
        }
    }

    @Test
    void anotherIssuerInTheDocumentIsRefused() {
        try (FakeOidcProvider fake = FakeOidcProvider.start()) {
            fake.claimIssuer("https://evil.example.com");
            OidcDiscoveryException e =
                    assertThrows(
                            OidcDiscoveryException.class,
                            () -> new OidcDiscoveryImpl().discover(fake.issuer()));
            assertTrue(e.getMessage().contains("https://evil.example.com"), e.getMessage());
        }
    }

    @Test
    void aTrailingSlashMustMatchTheDocument() {
        try (FakeOidcProvider fake = FakeOidcProvider.start()) {
            assertThrows(
                    OidcDiscoveryException.class,
                    () -> new OidcDiscoveryImpl().discover(fake.issuer() + "/"));
        }
    }

    @Test
    void anErrorAnswerIsRefused() {
        try (FakeOidcProvider fake = FakeOidcProvider.start()) {
            fake.answer(404);
            OidcDiscoveryException e =
                    assertThrows(
                            OidcDiscoveryException.class,
                            () -> new OidcDiscoveryImpl().discover(fake.issuer()));
            assertTrue(e.getMessage().contains("404"), e.getMessage());
        }
    }

    @Test
    void nothingListeningIsRefused() {
        int port;

        try (FakeOidcProvider fake = FakeOidcProvider.start()) {
            port = Integer.parseInt(fake.issuer().substring(fake.issuer().lastIndexOf(':') + 1));
        }

        assertThrows(
                OidcDiscoveryException.class,
                () -> new OidcDiscoveryImpl().discover("http://localhost:" + port));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://login.example.com",
                "ftp://login.example.com",
                "login.example.com",
                "https://login.example.com?x=1",
                "https://user@login.example.com",
                "",
                "  "
            })
    void issuersMustBeHttpsUrls(String issuer) {
        assertThrows(IllegalArgumentException.class, () -> OidcDiscoveryImpl.checkIssuer(issuer));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://accounts.google.com",
                "https://login.microsoftonline.com/abc/v2.0",
                "http://localhost:8080/realms/x",
                "http://127.0.0.1:9000"
            })
    void goodIssuers(String issuer) {
        assertEquals(issuer, OidcDiscoveryImpl.checkIssuer(issuer));
    }
}
