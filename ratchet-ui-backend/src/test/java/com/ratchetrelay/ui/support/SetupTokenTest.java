package com.ratchetrelay.ui.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;

public class SetupTokenTest {

    private static final String SHAPE =
            "[0-9A-HJKMNP-TV-Z]{5}-[0-9A-HJKMNP-TV-Z]{5}-[0-9A-HJKMNP-TV-Z]{5}-"
                    + "[0-9A-HJKMNP-TV-Z]{5}-[0-9A-HJKMNP-TV-Z]{6}";

    private final SecureRandom random = new SecureRandom();

    @Test
    void textIs26CrockfordCharactersInGroups() {
        Set<String> seen = new HashSet<>();

        for (int i = 0; i < 200; i++) {
            String text = SetupToken.newText(random);
            assertTrue(text.matches(SHAPE), text);
            seen.add(text);
        }

        assertEquals(200, seen.size());
    }

    @Test
    void theLastCharacterCarriesOnlyThreeBitsOfTheToken() {
        // 128 bits in 26 characters: the last one is 3 token bits and 2 zero bits, so a multiple of
        // 4.
        for (int i = 0; i < 200; i++) {
            String text = SetupToken.newText(random);
            int last = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".indexOf(text.charAt(text.length() - 1));
            assertEquals(0, last % 4, text);
        }
    }

    @Test
    void inputIsReadLeniently() {
        String text = SetupToken.newText(random);
        SetupToken token = SetupToken.of(text);
        assertTrue(token.matches(text));
        assertTrue(token.matches(text.toLowerCase(Locale.ROOT)));
        assertTrue(token.matches(text.replace("-", "")));
        assertTrue(token.matches("  " + text.replace("-", " ") + "\n"));
        assertTrue(token.matches(text.replace('0', 'O').replace('1', 'l')));
    }

    @Test
    void anotherTokenOrNothingDoesNotMatch() {
        SetupToken token = SetupToken.of(SetupToken.newText(random));
        assertFalse(token.matches(SetupToken.newText(random)));
        assertFalse(token.matches(""));
        assertFalse(token.matches(null));
    }

    @Test
    void theTokenNeverShows() {
        String text = SetupToken.newText(random);
        SetupToken token = SetupToken.of(text);
        assertEquals("SetupToken{hidden}", token.toString());
        assertNotEquals(text, token.toString());
    }
}
