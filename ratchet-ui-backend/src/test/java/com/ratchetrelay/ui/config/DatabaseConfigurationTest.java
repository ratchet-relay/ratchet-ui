package com.ratchetrelay.ui.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.model.setup.DatabaseConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@link DatabaseConfiguration#config}: the database from the values given. */
public class DatabaseConfigurationTest {

  private static final String URL = "jdbc:postgresql://db:5432/ui";

  @TempDir Path temp;

  @Test
  void theThreeValuesAndAPasswordKeptAsGiven() {
    DatabaseConfig c = DatabaseConfiguration.config(URL, " ui ", " pw ").orElseThrow();
    assertEquals(URL, c.url());
    assertEquals("ui", c.username());
    assertEquals(" pw ", c.password(), "a password may start or end with a space");
    assertEquals("", DatabaseConfiguration.config(URL, "ui", null).orElseThrow().password());
  }

  @Test
  void thePasswordFromAFile() throws IOException {
    Path file = temp.resolve("password");
    Files.writeString(file, "from-a-file\n");
    Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("r--------"));
    assertEquals(
        "from-a-file",
        DatabaseConfiguration.config(URL, "ui", "file:" + file).orElseThrow().password());

    Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"));
    IllegalArgumentException e =
        assertThrows(
            IllegalArgumentException.class,
            () -> DatabaseConfiguration.config(URL, "ui", "file:" + file));
    assertTrue(e.getMessage().startsWith("the database password: " + file), e.getMessage());
    assertFalse(e.getMessage().contains("from-a-file"));
  }

  @Test
  void noUrlOrUserIsNothingSetAndThePasswordIsNeverNamed() {
    assertTrue(DatabaseConfiguration.config(" ", "ui", "pw-123").isEmpty());
    assertTrue(DatabaseConfiguration.config(URL, null, "pw-123").isEmpty());
    IllegalArgumentException inUrl =
        assertThrows(
            IllegalArgumentException.class,
            () -> DatabaseConfiguration.config(URL + "?password=pw-123", "ui", ""));
    assertFalse(inUrl.getMessage().contains("pw-123"), inUrl.getMessage());
  }
}
