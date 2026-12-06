package com.ratchetrelay.ui.support;

import java.nio.file.Path;

/**
 * The directory holding the bootstrap file, the SQLite database and the development master key
 * file.
 */
public final class DataDirectory {

    private final Path path;

    private DataDirectory(Path path) {
        this.path = path;
    }

    /**
     * Opens the data directory, making it with mode {@code 0700} when it does not exist.
     *
     * @param path the directory, relative to the working directory or absolute
     * @return the directory
     */
    public static DataDirectory open(Path path) {
        Path absolute = path.toAbsolutePath().normalize();
        PrivateFiles.createDirectory(absolute);
        return new DataDirectory(absolute);
    }

    /**
     * The absolute path of the directory.
     *
     * @return the path
     */
    public Path path() {
        return path;
    }

    /**
     * A file in the directory.
     *
     * @param name the file name
     * @return its path
     */
    public Path resolve(String name) {
        return path.resolve(name);
    }

    @Override
    public String toString() {
        return path.toString();
    }
}
