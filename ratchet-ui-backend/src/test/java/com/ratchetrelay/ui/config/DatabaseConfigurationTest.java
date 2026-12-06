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

/** {@link DatabaseConfiguration#config}: the database from the fixed variables. */
public class DatabaseConfigurationTest {

    private static final String URL = "jdbc:postgresql://db:5432/ui";

    @TempDir Path temp;

    @Test
    void theThreeVariablesAndAPasswordKeptAsGiven() {
        DatabaseConfig c =
                DatabaseConfiguration.config(new RatchetUiConfiguration.Db(URL, " ui ", " pw "));
        assertEquals(URL, c.url());
        assertEquals("ui", c.username());
        assertEquals(" pw ", c.password(), "a password may start or end with a space");
        assertEquals(
                "",
                DatabaseConfiguration.config(new RatchetUiConfiguration.Db(URL, "ui", null))
                        .password());
    }

    @Test
    void thePasswordFromAFile() throws IOException {
        Path file = temp.resolve("password");
        Files.writeString(file, "from-a-file\n");
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("r--------"));
        assertEquals(
                "from-a-file",
                DatabaseConfiguration.config(
                                new RatchetUiConfiguration.Db(URL, "ui", "file:" + file))
                        .password());

        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"));
        IllegalStateException e =
                assertThrows(
                        IllegalStateException.class,
                        () ->
                                DatabaseConfiguration.config(
                                        new RatchetUiConfiguration.Db(URL, "ui", "file:" + file)));
        assertTrue(
                e.getMessage().startsWith("Cannot start: RATCHET_UI_DB_PASSWORD: " + file),
                e.getMessage());
        assertFalse(e.getMessage().contains("from-a-file"));
    }

    @Test
    void whatIsMissingIsNamedAndThePasswordNever() {
        IllegalStateException noUrl =
                assertThrows(
                        IllegalStateException.class,
                        () ->
                                DatabaseConfiguration.config(
                                        new RatchetUiConfiguration.Db(" ", "ui", "pw-123")));
        assertTrue(
                noUrl.getMessage().startsWith("Cannot start: RATCHET_UI_DB_URL is not set"),
                noUrl.getMessage());
        IllegalStateException noUser =
                assertThrows(
                        IllegalStateException.class,
                        () ->
                                DatabaseConfiguration.config(
                                        new RatchetUiConfiguration.Db(URL, null, "pw-123")));
        assertTrue(
                noUser.getMessage().startsWith("Cannot start: RATCHET_UI_DB_USERNAME is not set"),
                noUser.getMessage());
        IllegalStateException inUrl =
                assertThrows(
                        IllegalStateException.class,
                        () ->
                                DatabaseConfiguration.config(
                                        new RatchetUiConfiguration.Db(
                                                URL + "?password=pw-123", "ui", "")));
        assertFalse(inUrl.getMessage().contains("pw-123"), inUrl.getMessage());

        for (IllegalStateException e : new IllegalStateException[] {noUrl, noUser}) {
            assertFalse(e.getMessage().contains("pw-123"));
        }
    }
}
