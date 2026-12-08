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

public class LogTokenTest {

  private static final String SHAPE = "ratchet_[0-9A-HJKMNP-TV-Z]{26}";

  private final SecureRandom random = new SecureRandom();

  @Test
  void textIsThePrefixAnd26CrockfordCharacters() {
    Set<String> seen = new HashSet<>();

    for (int i = 0; i < 200; i++) {
      String text = LogToken.newText(random);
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
      String text = LogToken.newText(random);
      int last = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".indexOf(text.charAt(text.length() - 1));
      assertEquals(0, last % 4, text);
    }
  }

  @Test
  void inputIsReadLeniently() {
    String text = LogToken.newText(random);
    LogToken token = LogToken.of(text);
    assertTrue(token.matches(text));
    assertTrue(token.matches(text.toLowerCase(Locale.ROOT)));
    assertTrue(token.matches(text.replace("-", "")));
    assertTrue(token.matches("  " + text.replace("-", " ") + "\n"));
    assertTrue(token.matches(text.replace('0', 'O').replace('1', 'l')));
    assertTrue(token.matches(text.substring(LogToken.PREFIX.length())), "without the prefix");
    assertTrue(token.matches("RATCHET_" + text.substring(LogToken.PREFIX.length())));
    String grouped = text.substring(LogToken.PREFIX.length(), 13) + "-" + text.substring(13);
    assertTrue(token.matches(grouped), "dashes ignored");
  }

  @Test
  void anotherTokenOrNothingDoesNotMatch() {
    LogToken token = LogToken.of(LogToken.newText(random));
    assertFalse(token.matches(LogToken.newText(random)));
    assertFalse(token.matches(""));
    assertFalse(token.matches(null));
  }

  @Test
  void theTokenNeverShows() {
    String text = LogToken.newText(random);
    LogToken token = LogToken.of(text);
    assertEquals("LogToken{hidden}", token.toString());
    assertNotEquals(text, token.toString());
  }
}
