package com.ratchetrelay.ui.model.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

public class LoginMethodTest {

    @ParameterizedTest
    @ValueSource(
            strings = {"a", "google", "corp-sso", "x1", "0123456789012345678901234567890123456789"})
    void goodSlugs(String slug) {
        assertEquals(slug, LoginMethod.checkSlug(slug));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "-a",
                "a-",
                "Corp",
                "a_b",
                "a b",
                "a/b",
                "01234567890123456789012345678901234567890"
            })
    void badSlugs(String slug) {
        assertThrows(IllegalArgumentException.class, () -> LoginMethod.checkSlug(slug));
    }

    @ParameterizedTest
    @CsvSource({
        "Corporate SSO,corporate-sso",
        "  Okta (EU) ,okta-eu",
        "Google,google",
        "a---b,a-b"
    })
    void slugsFromNames(String name, String slug) {
        assertEquals(slug, LoginMethod.slugFrom(name).orElseThrow());
    }

    @Test
    void noSlugFromANameWithoutLettersOrDigits() {
        assertFalse(LoginMethod.slugFrom("--- ***").isPresent());
        assertFalse(LoginMethod.slugFrom(null).isPresent());
    }

    @Test
    void longNamesGiveValidSlugs() {
        String slug = LoginMethod.slugFrom("a".repeat(39) + " b c d").orElseThrow();
        assertEquals(slug, LoginMethod.checkSlug(slug));
    }
}
