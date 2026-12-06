package com.ratchetrelay.ui.crypto;

import com.ratchetrelay.ui.exception.CryptoException;
import com.ratchetrelay.ui.support.DataDirectory;
import com.ratchetrelay.ui.support.PrivateFiles;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;

/**
 * The master key in {@code master.key} in the data directory (mode {@code 0600}, base64). For
 * development: anyone who can read the data directory can read every secret; the UI warns about it.
 */
public final class FileMasterKeySource implements MasterKeySource {

    /** The kind name. */
    public static final String KIND = "file";

    /** The file name in the data directory. */
    public static final String NAME = "master.key";

    private final Path path;
    private final SecureRandom random;

    /**
     * @param directory the data directory
     * @param random the source of randomness for a new key
     */
    public FileMasterKeySource(DataDirectory directory, SecureRandom random) {
        this.path = directory.resolve(NAME);
        this.random = random;
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public boolean isAvailable() {
        return Files.exists(path);
    }

    @Override
    public MasterKey load() {
        if (!Files.exists(path)) {
            throw new CryptoException("the master key file " + path + " is missing");
        }

        try {
            return MasterKey.fromBase64(Files.readString(path, StandardCharsets.US_ASCII));
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + path, e);
        } catch (CryptoException e) {
            throw new CryptoException("the master key file " + path + ": " + e.getMessage());
        }
    }

    /**
     * Loads the key, making a new one first when the file does not exist.
     *
     * @return the key
     */
    public MasterKey loadOrCreate() {
        if (!Files.exists(path)) {
            MasterKey key = MasterKey.generate(random);
            PrivateFiles.createNew(
                    path, (key.toBase64() + "\n").getBytes(StandardCharsets.US_ASCII));
            return key;
        }

        return load();
    }
}
