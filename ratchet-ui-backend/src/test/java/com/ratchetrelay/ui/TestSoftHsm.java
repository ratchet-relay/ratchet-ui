package com.ratchetrelay.ui;

import com.ratchetrelay.ui.crypto.Pkcs11Token;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;

/**
 * SoftHSM2, a software PKCS#11 token, for the tests of issuer keys on a token. The library reads
 * its configuration from {@code SOFTHSM2_CONF}, which the build sets for the test JVM (failsafe),
 * with the same path in {@code -Dratchet.ui.test.softhsm.conf}: only when both agree (so never a
 * developer's own SoftHSM2 set-up) the first use in a JVM writes that file, empties the token
 * directory beside it and makes two tokens before the library is loaded: {@link #token()} for the
 * tests, and {@link #spare()} for a test that gives a wrong PIN (a token's login is shared by the
 * whole process). Skipped, with a message, when SoftHSM2 is not installed ({@code brew install
 * softhsm}, {@code apt-get install softhsm2}). The library and the tool can be named by {@code
 * -Dratchet.ui.test.softhsm.library} and {@code -Dratchet.ui.test.softhsm.util}.
 */
public final class TestSoftHsm {

  /** The user PIN of both tokens. */
  public static final String PIN = "246810";

  private static final List<String> LIBRARIES =
      List.of(
          "/opt/homebrew/lib/softhsm/libsofthsm2.so",
          "/usr/local/lib/softhsm/libsofthsm2.so",
          "/usr/lib/softhsm/libsofthsm2.so",
          "/usr/lib/x86_64-linux-gnu/softhsm/libsofthsm2.so",
          "/usr/lib/aarch64-linux-gnu/softhsm/libsofthsm2.so");
  private static final List<String> UTILS =
      List.of(
          "/opt/homebrew/bin/softhsm2-util",
          "/usr/local/bin/softhsm2-util",
          "/usr/bin/softhsm2-util");
  private static final Pattern SLOT = Pattern.compile("reassigned to slot (\\d+)");

  private static Tokens tokens;

  /**
   * A token on SoftHSM2.
   *
   * @param library the PKCS#11 library
   * @param slot its slot id
   */
  public record Token(Path library, long slot) {

    /**
     * @return a new object for the token, as the UI makes one at each start
     */
    public Pkcs11Token open() {
      return open(PIN);
    }

    /**
     * @param pin the PIN to log in with
     * @return a new object for the token
     */
    public Pkcs11Token open(String pin) {
      return new Pkcs11Token(library, slot, 0, pin);
    }

    /**
     * @return the properties that give the UI this token
     */
    public Map<String, String> properties() {
      return Map.of(
          "ratchet.ui.issuer.pkcs11.library", library.toString(),
          "ratchet.ui.issuer.pkcs11.slot", Long.toString(slot),
          "ratchet.ui.issuer.pkcs11.pin", PIN);
    }
  }

  private record Tokens(Token main, Token spare) {}

  private TestSoftHsm() {}

  /**
   * @return the token the tests keep keys on
   */
  public static Token token() {
    return tokens().main();
  }

  /**
   * @return a token for a test that logs in with a wrong PIN
   */
  public static Token spare() {
    return tokens().spare();
  }

  private static synchronized Tokens tokens() {
    String conf = System.getenv("SOFTHSM2_CONF");
    String ours = System.getProperty("ratchet.ui.test.softhsm.conf");
    Path library = first("ratchet.ui.test.softhsm.library", LIBRARIES);
    Path util = first("ratchet.ui.test.softhsm.util", UTILS);
    Assumptions.assumeTrue(
        conf != null && conf.equals(ours) && library != null && util != null,
        "SoftHSM2 is not installed, or SOFTHSM2_CONF is not the build's (run through Maven): the"
            + " tests of issuer keys on a PKCS#11 token are skipped");

    if (tokens == null) {
      tokens = make(Path.of(conf), library, util);
    }

    return tokens;
  }

  private static Tokens make(Path conf, Path library, Path util) {
    try {
      Path dir = conf.toAbsolutePath().getParent().resolve("tokens");
      delete(dir);
      Files.createDirectories(dir);
      String text =
          """
          directories.tokendir = %s
          objectstore.backend = file
          log.level = ERROR
          """
              .formatted(dir);
      Files.writeString(conf, text);
      long main = init(conf, util, "ratchet-ui-test");
      long spare = init(conf, util, "ratchet-ui-spare");
      return new Tokens(new Token(library, main), new Token(library, spare));
    } catch (IOException e) {
      throw new IllegalStateException("cannot set up SoftHSM2 at " + conf, e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("interrupted while setting up SoftHSM2", e);
    }
  }

  /** Makes a token in a free slot and gives its slot id. */
  private static long init(Path conf, Path util, String label)
      throws IOException, InterruptedException {
    List<String> command = new ArrayList<>();
    command.addAll(List.of(util.toString(), "--init-token", "--free", "--label", label));
    command.addAll(List.of("--so-pin", "13579135", "--pin", PIN));
    ProcessBuilder b = new ProcessBuilder(command).redirectErrorStream(true);
    b.environment().put("SOFTHSM2_CONF", conf.toString());
    Process p = b.start();
    String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    Matcher m = SLOT.matcher(out);

    if (p.waitFor() != 0 || !m.find()) {
      throw new IllegalStateException("softhsm2-util --init-token failed: " + out);
    }

    return Long.parseLong(m.group(1));
  }

  private static Path first(String property, List<String> candidates) {
    String given = System.getProperty(property);

    if (given != null && !given.isBlank()) {
      return Path.of(given);
    }

    for (String c : candidates) {
      if (Files.isRegularFile(Path.of(c))) {
        return Path.of(c);
      }
    }

    return null;
  }

  private static void delete(Path dir) throws IOException {
    if (!Files.exists(dir)) {
      return;
    }

    try (Stream<Path> all = Files.walk(dir)) {
      for (Path p : all.sorted(Comparator.reverseOrder()).toList()) {
        Files.delete(p);
      }
    }
  }
}
