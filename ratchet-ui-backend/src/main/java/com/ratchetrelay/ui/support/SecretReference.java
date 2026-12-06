package com.ratchetrelay.ui.support;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumSet;
import java.util.Set;

/**
 * A secret given by an environment variable or property: the value itself, or {@code file:} and an
 * absolute path to a file that holds it ({@code file:/run/secrets/key}, or the URI form {@code
 * file:///run/secrets/key}). A file is checked each time it is read: a regular file the process can
 * read, with no permission for others and no write for the group (group read is allowed, as a
 * Kubernetes secret mounted with {@code fsGroup} and {@code defaultMode: 0440} gives). Symbolic
 * links are followed. On a file system without POSIX permissions a file is refused. Messages name
 * the variable and the path, never the secret.
 */
public final class SecretReference {

    /** What starts a file reference. */
    public static final String FILE_PREFIX = "file:";

    /**
     * The advice for a Kubernetes secret volume: its files are owned by root, so a pod that does
     * not run as root reads only through the group.
     */
    private static final String KUBERNETES =
            "a Kubernetes secret volume: defaultMode 0440 with the pod's fsGroup, or 0400 only if the"
                    + " pod runs as root";

    /** The largest file read: a secret is short, anything bigger is the wrong file. */
    static final int MAX_FILE_BYTES = 64 * 1024;

    private static final Set<PosixFilePermission> TOO_LOOSE =
            EnumSet.of(
                    PosixFilePermission.GROUP_WRITE,
                    PosixFilePermission.OTHERS_READ,
                    PosixFilePermission.OTHERS_WRITE,
                    PosixFilePermission.OTHERS_EXECUTE);

    private SecretReference() {}

    /**
     * Whether a value is a file reference.
     *
     * @param given the value as given
     * @return true when it starts with {@code file:}
     */
    public static boolean isFile(String given) {
        return given.startsWith(FILE_PREFIX);
    }

    /**
     * The secret: the value itself, or what its file holds without the line end at its end.
     *
     * @param name the variable, for messages, such as {@code RATCHET_UI_MASTER_KEY}
     * @param given the value as given, not blank
     * @return the secret
     * @throws IllegalStateException when the file reference or the file is not usable
     */
    public static String resolve(String name, String given) {
        return isFile(given) ? read(name, path(name, given)) : given;
    }

    /**
     * The path of a file reference.
     *
     * @param name the variable, for messages
     * @param given the value, starting with {@code file:}
     * @return the absolute path
     * @throws IllegalStateException when the path is not absolute or the URI is not a local file
     */
    public static Path path(String name, String given) {
        String rest = given.substring(FILE_PREFIX.length());
        Path path;

        try {
            path = rest.startsWith("//") ? Path.of(URI.create(given)) : Path.of(rest);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    name + ": not a local file reference: use file:/absolute/path", e);
        }

        if (!path.isAbsolute()) {
            throw new IllegalStateException(
                    name + ": the file path must be absolute (file:/absolute/path), not " + rest);
        }

        return path;
    }

    /**
     * Reads a secret file after checking it.
     *
     * @param name the variable, for messages
     * @param file the file
     * @return what it holds, without one line end at its end
     * @throws IllegalStateException when the file is missing, not readable, too open or too big
     */
    public static String read(String name, Path file) {
        check(name, file);
        byte[] bytes;

        try (InputStream in = Files.newInputStream(file)) {
            bytes = in.readNBytes(MAX_FILE_BYTES + 1);
        } catch (IOException e) {
            throw new IllegalStateException(name + ": cannot read " + file, e);
        }

        if (bytes.length > MAX_FILE_BYTES) {
            throw new IllegalStateException(
                    name + ": " + file + " is bigger than " + MAX_FILE_BYTES + " bytes");
        }

        String text = new String(bytes, StandardCharsets.UTF_8);

        if (text.endsWith("\r\n")) {
            return text.substring(0, text.length() - 2);
        }

        return text.endsWith("\n") ? text.substring(0, text.length() - 1) : text;
    }

    private static void check(String name, Path file) {
        PosixFileAttributeView view =
                Files.getFileAttributeView(file, PosixFileAttributeView.class);

        if (view == null) {
            throw new IllegalStateException(
                    name
                            + ": "
                            + file
                            + " is on a file system without POSIX permissions, which cannot be"
                            + " checked: give the value itself instead of a file");
        }

        if (!Files.exists(file)) {
            throw new IllegalStateException(name + ": " + file + " does not exist");
        }

        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException(name + ": " + file + " is not a file");
        }

        Set<PosixFilePermission> permissions;

        try {
            permissions = view.readAttributes().permissions();
        } catch (IOException e) {
            throw new IllegalStateException(name + ": cannot read the permissions of " + file, e);
        }

        Set<PosixFilePermission> loose = EnumSet.noneOf(PosixFilePermission.class);
        loose.addAll(permissions);
        loose.retainAll(TOO_LOOSE);

        if (!loose.isEmpty()) {
            throw new IllegalStateException(
                    name
                            + ": "
                            + file
                            + " is "
                            + PosixFilePermissions.toString(permissions)
                            + ": others must have no permission and the group no write (chmod"
                            + " 0400, or 0440 for a group; "
                            + KUBERNETES
                            + ")");
        }

        if (!Files.isReadable(file)) {
            throw new IllegalStateException(
                    name
                            + ": "
                            + file
                            + " is not readable by this process (the owner or the group must be"
                            + " able to read it; "
                            + KUBERNETES
                            + ")");
        }
    }
}
