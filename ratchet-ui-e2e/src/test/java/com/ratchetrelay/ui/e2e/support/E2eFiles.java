package com.ratchetrelay.ui.e2e.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Where the browser tests find the application under test and put what they leave behind, from the
 * system properties Failsafe sets ({@code ratchet.ui.e2e.jar}, {@code ratchet.ui.e2e.output}).
 */
public final class E2eFiles {

  private E2eFiles() {}

  /**
   * @return the backend's boot jar, which Maven copies to {@code target/app/ratchet-ui.jar}
   */
  public static Path applicationJar() {
    String name = System.getProperty("ratchet.ui.e2e.jar");

    if (name == null) {
      throw new IllegalStateException(
          "-Dratchet.ui.e2e.jar is not set: run the browser tests through Maven (README)");
    }

    Path jar = Path.of(name);

    if (!Files.isRegularFile(jar)) {
      throw new IllegalStateException("The application jar " + jar + " does not exist");
    }

    return jar;
  }

  /**
   * @return the directory of the applications' logs, one file per test class
   */
  public static Path logs() {
    return directory(output().resolve("e2e-logs"));
  }

  /**
   * @param testClass the test class's simple name
   * @return the directory of that class's traces and screenshots of failed tests
   */
  public static Path traces(String testClass) {
    return directory(output().resolve("e2e-traces").resolve(testClass));
  }

  private static Path output() {
    return Path.of(System.getProperty("ratchet.ui.e2e.output", "target"));
  }

  private static Path directory(Path dir) {
    try {
      return Files.createDirectories(dir);
    } catch (IOException e) {
      throw new UncheckedIOException("cannot make " + dir, e);
    }
  }
}
