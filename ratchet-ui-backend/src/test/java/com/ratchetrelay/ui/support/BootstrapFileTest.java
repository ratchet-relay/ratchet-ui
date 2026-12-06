package com.ratchetrelay.ui.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.TestProperties;
import com.ratchetrelay.ui.config.BootstrapSettings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

public class BootstrapFileTest {

    @TempDir Path temp;

    @Test
    void theDataDirectoryIsOwnerOnly() throws IOException {
        DataDirectory directory = DataDirectory.open(temp.resolve("a/data"));
        assertEquals(
                "rwx------",
                PosixFilePermissions.toString(Files.getPosixFilePermissions(directory.path())));
    }

    @Test
    void writesOwnerOnlyAndMerges() throws IOException {
        BootstrapFile file = new BootstrapFile(DataDirectory.open(temp));
        assertTrue(file.read().isEmpty());
        file.putAll(Map.of("a", "1", "b", "x=y:z"));
        file.putAll(Map.of("b", "2", "c", "3"));
        assertEquals(Map.of("a", "1", "b", "2", "c", "3"), file.read());
        assertEquals(
                "rw-------",
                PosixFilePermissions.toString(Files.getPosixFilePermissions(file.path())));

        try (Stream<Path> files = Files.list(temp)) {
            assertEquals(List.of(file.path()), files.toList(), "no temporary file left");
        }
    }

    @Test
    void aPresetWinsAndIsNeverWritten() {
        BootstrapFile file = new BootstrapFile(DataDirectory.open(temp));
        file.putAll(Map.of(BootstrapSettings.DB_URL, "jdbc:sqlite:/stored"));
        MockEnvironment environment =
                new MockEnvironment()
                        .withProperty(BootstrapSettings.DB_URL, "jdbc:postgresql://db/ui")
                        .withProperty(BootstrapSettings.DB_PASSWORD, "from-environment")
                        .withProperty(BootstrapSettings.PUBLIC_URL, "  ");
        BootstrapSettings settings =
                new BootstrapSettings(
                        TestProperties.of(environment),
                        TestProperties.masterKey(environment),
                        file);

        assertEquals(
                Optional.of("jdbc:postgresql://db/ui"), settings.get(BootstrapSettings.DB_URL));
        assertTrue(settings.isPreset(BootstrapSettings.DB_URL));
        assertFalse(settings.isPreset(BootstrapSettings.PUBLIC_URL), "blank is not set");

        settings.store(
                Map.of(
                        BootstrapSettings.DB_PASSWORD,
                        "typed",
                        BootstrapSettings.DB_KIND,
                        "postgresql"));
        assertFalse(
                file.read().containsKey(BootstrapSettings.DB_PASSWORD),
                "a preset secret stays off the disk");
        assertEquals("postgresql", file.read().get(BootstrapSettings.DB_KIND));
    }
}
