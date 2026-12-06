package com.ratchetrelay.ui.support;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.model.auth.ExternalIdentity;
import java.util.Optional;
import org.junit.jupiter.api.Test;

public class LocalAccountRulesTest {

    @Test
    void userNames() {
        assertEquals("alice", LocalAccountRules.userName("Alice"));
        assertEquals("a.b_c-d@e", LocalAccountRules.userName(" a.b_c-d@E "));
        assertEquals("abc", LocalAccountRules.userName("abc"));
        assertEquals(64, LocalAccountRules.userName("a".repeat(64)).length());

        for (String bad :
                new String[] {null, "", "ab", "a".repeat(65), "a b c", "élise", "a/b", "a+b"}) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> LocalAccountRules.userName(bad),
                    String.valueOf(bad));
        }

        assertEquals(Optional.empty(), LocalAccountRules.userNameIfValid("x"));
    }

    @Test
    void passwords() {
        assertDoesNotThrow(() -> LocalAccountRules.password("twelve chars", "alice"));
        assertDoesNotThrow(() -> LocalAccountRules.password("ünïcödé-pässwörd", "alice"));
        IllegalArgumentException shortOne =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> LocalAccountRules.password("eleven char", "alice"));
        assertFalse(
                shortOne.getMessage().contains("eleven char"),
                "the message never holds the password");
        assertThrows(
                IllegalArgumentException.class, () -> LocalAccountRules.password(null, "alice"));
        assertThrows(
                IllegalArgumentException.class,
                () -> LocalAccountRules.password("my name is ALICE!", "alice"));
        assertThrows(
                IllegalArgumentException.class,
                () -> LocalAccountRules.password("x".repeat(73), "alice"));
        assertDoesNotThrow(() -> LocalAccountRules.password("x".repeat(72), "alice"));
        assertThrows(
                IllegalArgumentException.class,
                () -> LocalAccountRules.password("é".repeat(37), "alice"),
                "74 bytes in UTF-8");
        assertTrue(LocalAccountRules.fits("x".repeat(72)));
    }

    @Test
    void emailsAndNames() {
        assertEquals(
                Optional.of("bob@example.com"),
                LocalAccountRules.normalizeEmail(" Bob@Example.COM "));
        assertEquals(Optional.empty(), LocalAccountRules.normalizeEmail("bob"));
        assertEquals(Optional.empty(), LocalAccountRules.normalizeEmail("@example.com"));
        assertEquals(Optional.empty(), LocalAccountRules.normalizeEmail("bob@"));
        assertEquals(Optional.empty(), LocalAccountRules.normalizeEmail(null));
        assertEquals("fallback", LocalAccountRules.displayName("  ", "fallback"));
        assertEquals(200, LocalAccountRules.displayName("n".repeat(300), "x").length());
    }

    @Test
    void anIdentityOnlyHasAVerifiedEmailWhenItHasOne() {
        ExternalIdentity none =
                ExternalIdentity.builder("corp", "https://idp", "s").email(null, true).build();
        assertFalse(none.emailVerified());
        ExternalIdentity bad =
                ExternalIdentity.builder("corp", "https://idp", "s")
                        .email("not-an-address", true)
                        .build();
        assertFalse(bad.emailVerified());
        assertTrue(bad.email().isEmpty());
        ExternalIdentity ok =
                ExternalIdentity.builder("corp", "https://idp", "s").email("A@B.org", true).build();
        assertEquals("a@b.org", ok.email().orElseThrow());
        assertTrue(ok.emailVerified());
    }
}
