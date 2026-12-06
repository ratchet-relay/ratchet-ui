package com.ratchetrelay.ui.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** {@link SecretReference}: the value or a file, and the checks of the file. */
public class SecretReferenceTest {

    private static final String SECRET = "s3cret value";

    @TempDir Path temp;

    @Test
    void aValueIsItself() {
        assertEquals(SECRET, SecretReference.resolve("V", SECRET));
        assertFalse(SecretReference.isFile(SECRET));
    }

    @ParameterizedTest
    @ValueSource(strings = {"r--------", "rw-------", "r--r-----", "rw-r-----"})
    void aPrivateFileOrOneTheGroupMayRead(String mode) throws IOException {
        Path file = secret(SECRET + "\n", mode);
        assertEquals(SECRET, SecretReference.resolve("V", "file:" + file));
    }

    @Test
    void theUriFormAndOneLineEndAtTheEnd() throws IOException {
        Path file = secret(SECRET + "\r\n", "r--------");
        assertEquals(SECRET, SecretReference.resolve("V", file.toUri().toString()));
        Path two = secret(SECRET + "\n\n", "r--------");
        assertEquals(SECRET + "\n", SecretReference.resolve("V", "file:" + two), "only one");
    }

    @ParameterizedTest
    @ValueSource(strings = {"rw-r--r--", "r-----r--", "rw--w----", "r-------x", "rw-rw----"})
    void tooOpenIsRefused(String mode) throws IOException {
        Path file = secret(SECRET, mode);
        IllegalStateException e =
                assertThrows(
                        IllegalStateException.class,
                        () -> SecretReference.resolve("RATCHET_UI_DB_PASSWORD", "file:" + file));
        assertTrue(
                e.getMessage().startsWith("RATCHET_UI_DB_PASSWORD: " + file + " is " + mode),
                e.getMessage());
        assertTrue(
                e.getMessage().contains("defaultMode 0440 with the pod's fsGroup"), e.getMessage());
        assertFalse(e.getMessage().contains(SECRET));
    }

    @Test
    void aLinkIsFollowedAndTheFileChecked() throws IOException {
        Path file = secret(SECRET, "r--------");
        Path link = Files.createSymbolicLink(temp.resolve("link"), file);
        assertEquals(SECRET, SecretReference.resolve("V", "file:" + link));

        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("r--r--r--"));
        assertThrows(
                IllegalStateException.class, () -> SecretReference.resolve("V", "file:" + link));
    }

    @Test
    void aRelativeMissingOrOtherPathIsRefused() throws IOException {
        assertTrue(
                assertThrows(
                                IllegalStateException.class,
                                () -> SecretReference.resolve("V", "file:secrets/key"))
                        .getMessage()
                        .contains("must be absolute"));
        assertTrue(
                assertThrows(
                                IllegalStateException.class,
                                () -> SecretReference.resolve("V", "file://host/key"))
                        .getMessage()
                        .contains("not a local file reference"));
        assertTrue(
                assertThrows(
                                IllegalStateException.class,
                                () ->
                                        SecretReference.resolve(
                                                "V", "file:" + temp.resolve("missing")))
                        .getMessage()
                        .endsWith("does not exist"));
        Path directory = Files.createDirectory(temp.resolve("dir"));
        assertTrue(
                assertThrows(
                                IllegalStateException.class,
                                () -> SecretReference.resolve("V", "file:" + directory))
                        .getMessage()
                        .endsWith("is not a file"));
    }

    @Test
    void aBigFileIsTheWrongFile() throws IOException {
        Path file = secret("x".repeat(SecretReference.MAX_FILE_BYTES + 1), "r--------");
        assertTrue(
                assertThrows(
                                IllegalStateException.class,
                                () -> SecretReference.resolve("V", "file:" + file))
                        .getMessage()
                        .contains("bigger than"));
    }

    @Test
    void aFileSystemWithoutPosixPermissionsIsRefused() throws IOException {
        Path zip = temp.resolve("secrets.zip");

        try (FileSystem fs =
                FileSystems.newFileSystem(
                        URI.create("jar:" + zip.toUri()), Map.of("create", "true"))) {
            Path file = fs.getPath("/key");
            Files.writeString(file, SECRET);
            IllegalStateException e =
                    assertThrows(
                            IllegalStateException.class, () -> SecretReference.read("V", file));
            assertTrue(e.getMessage().contains("without POSIX permissions"), e.getMessage());
            assertTrue(e.getMessage().contains("give the value itself"), e.getMessage());
        }
    }

    private Path secret(String content, String mode) throws IOException {
        Path file = Files.createTempFile(temp, "secret", null);
        Files.writeString(file, content);
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString(mode));
        return file;
    }
}
