package com.ratchetrelay.ui.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;

/** Files only the owner may read: the data directory, the bootstrap file, the master key file. */
public final class PrivateFiles {

    private static final Set<PosixFilePermission> FILE =
            PosixFilePermissions.fromString("rw-------");
    private static final Set<PosixFilePermission> DIRECTORY =
            PosixFilePermissions.fromString("rwx------");

    private PrivateFiles() {}

    /**
     * Makes a directory (and its parents) with mode {@code 0700} when it does not exist.
     *
     * @param directory the directory
     */
    public static void createDirectory(Path directory) {
        try {
            if (!Files.isDirectory(directory)) {
                if (posix(directory.toAbsolutePath().getRoot())) {
                    Files.createDirectories(
                            directory, PosixFilePermissions.asFileAttribute(DIRECTORY));
                } else {
                    Files.createDirectories(directory);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("cannot create the directory " + directory, e);
        }
    }

    /**
     * Writes a file with mode {@code 0600} in one step: a reader sees the old content or the new,
     * never a part. Replaces the file if it exists.
     *
     * @param target the file
     * @param content the new content
     */
    public static void writeAtomically(Path target, byte[] content) {
        Path directory = target.toAbsolutePath().getParent();
        Path temp = null;

        try {
            temp =
                    Files.createTempFile(
                            directory,
                            "." + target.getFileName(),
                            ".tmp",
                            fileAttributes(directory));
            Files.write(temp, content);
            Files.move(
                    temp,
                    target,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
            temp = null;
        } catch (IOException e) {
            throw new UncheckedIOException("cannot write " + target, e);
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // The write already failed; that is the error to report.
                }
            }
        }
    }

    /**
     * Writes a new file with mode {@code 0600}; fails when the file exists.
     *
     * @param target the file
     * @param content the content
     * @throws FileAlreadyExistsException wrapped in an {@link UncheckedIOException} when it exists
     */
    public static void createNew(Path target, byte[] content) {
        Path directory = target.toAbsolutePath().getParent();

        try {
            Files.createFile(target, fileAttributes(directory));
            Files.write(target, content);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot create " + target, e);
        }
    }

    private static FileAttribute<?>[] fileAttributes(Path directory) {
        if (posix(directory)) {
            return new FileAttribute<?>[] {PosixFilePermissions.asFileAttribute(FILE)};
        }

        return new FileAttribute<?>[0];
    }

    private static boolean posix(Path path) {
        return path.getFileSystem().supportedFileAttributeViews().contains("posix");
    }
}
