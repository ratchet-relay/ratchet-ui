package com.ratchetrelay.ui.support;

import java.io.IOException;
import java.io.Reader;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * {@code ratchet-ui.properties} in the data directory (mode {@code 0600}): what the setup wizard
 * chose that is needed before the database can be read (the database itself, the master key source,
 * the public URL). May hold the PostgreSQL password; production sets that by environment instead.
 */
public final class BootstrapFile {

    /** The file name in the data directory. */
    public static final String NAME = "ratchet-ui.properties";

    private static final String HEADER =
            "Written by the Ratchet UI setup. Mode 0600: it may hold a database password.";

    private final Path path;
    private final ReentrantLock lock = new ReentrantLock();

    /**
     * @param directory the data directory
     */
    public BootstrapFile(DataDirectory directory) {
        this.path = directory.resolve(NAME);
    }

    /**
     * The path of the file.
     *
     * @return the path
     */
    public Path path() {
        return path;
    }

    /**
     * Reads every value; empty when the file does not exist.
     *
     * @return the values, unmodifiable
     */
    public Map<String, String> read() {
        lock.lock();

        try {
            return Collections.unmodifiableMap(load());
        } finally {
            lock.unlock();
        }
    }

    /**
     * Adds or replaces values and writes the file in one step.
     *
     * @param values the values to add or replace
     */
    public void putAll(Map<String, String> values) {
        lock.lock();

        try {
            TreeMap<String, String> all = load();
            all.putAll(values);
            Properties properties = new Properties();
            properties.putAll(all);
            StringWriter out = new StringWriter();
            properties.store(out, HEADER);
            PrivateFiles.writeAtomically(
                    path, out.toString().getBytes(StandardCharsets.ISO_8859_1));
        } catch (IOException e) {
            throw new UncheckedIOException("cannot write " + path, e);
        } finally {
            lock.unlock();
        }
    }

    private TreeMap<String, String> load() {
        TreeMap<String, String> values = new TreeMap<>();

        if (!Files.exists(path)) {
            return values;
        }

        Properties properties = new Properties();

        try (Reader in = Files.newBufferedReader(path, StandardCharsets.ISO_8859_1)) {
            properties.load(in);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + path, e);
        }

        for (String name : properties.stringPropertyNames()) {
            values.put(name, properties.getProperty(name));
        }

        return values;
    }
}
