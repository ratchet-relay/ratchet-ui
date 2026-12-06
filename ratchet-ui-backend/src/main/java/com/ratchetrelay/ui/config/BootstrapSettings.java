package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.support.BootstrapFile;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * The bootstrap values: a property or environment variable (a "preset", which the wizard shows as
 * done and does not change) wins over the bootstrap file. Environment variables use Spring's
 * relaxed names: {@code RATCHET_UI_DB_URL} for {@code ratchet.ui.db.url}.
 */
public final class BootstrapSettings {

    /** The public URL of the UI. */
    public static final String PUBLIC_URL = RatchetUiConfiguration.PREFIX + ".public-url";

    /** {@code sqlite} or {@code postgresql}. */
    public static final String DB_KIND = RatchetUiConfiguration.PREFIX + ".db.kind";

    /** The JDBC URL. */
    public static final String DB_URL = RatchetUiConfiguration.PREFIX + ".db.url";

    /** The database user (PostgreSQL). */
    public static final String DB_USERNAME = RatchetUiConfiguration.PREFIX + ".db.username";

    /** The database password (PostgreSQL). */
    public static final String DB_PASSWORD = RatchetUiConfiguration.PREFIX + ".db.password";

    /** {@code environment} or {@code file}. */
    public static final String MASTER_KEY_SOURCE =
            RatchetUiConfiguration.PREFIX + ".master-key.source";

    /** The master key itself, base64 of 32 bytes; never in the bootstrap file. */
    public static final String MASTER_KEY = RatchetUiConfiguration.PREFIX + ".master-key";

    private final RatchetUiConfiguration ui;
    private final MasterKeyConfiguration masterKey;
    private final BootstrapFile file;

    /**
     * @param ui the properties
     * @param masterKey the master key's source property
     * @param file the bootstrap file
     */
    public BootstrapSettings(
            RatchetUiConfiguration ui, MasterKeyConfiguration masterKey, BootstrapFile file) {
        this.ui = ui;
        this.masterKey = masterKey;
        this.file = file;
    }

    /**
     * The value set by property or environment variable.
     *
     * @param key the key
     * @return the value, empty when not set or blank
     */
    public Optional<String> preset(String key) {
        String value =
                switch (key) {
                    case PUBLIC_URL -> ui.publicUrl();
                    case DB_KIND -> ui.db().kind();
                    case DB_URL -> ui.db().url();
                    case DB_USERNAME -> ui.db().username();
                    case DB_PASSWORD -> ui.db().password();
                    case MASTER_KEY_SOURCE -> masterKey.source();
                    case MASTER_KEY -> ui.masterKey();
                    default -> throw new IllegalArgumentException("not a bootstrap value: " + key);
                };
        return value == null || value.isBlank() ? Optional.empty() : Optional.of(value.strip());
    }

    /**
     * Whether a property or environment variable sets the value.
     *
     * @param key the key
     * @return true when preset
     */
    public boolean isPreset(String key) {
        return preset(key).isPresent();
    }

    /**
     * The value in the bootstrap file.
     *
     * @param key the key
     * @return the value, empty when not there
     */
    public Optional<String> stored(String key) {
        String value = file.read().get(key);
        return value == null || value.isBlank() ? Optional.empty() : Optional.of(value);
    }

    /**
     * The value in effect: the preset, else the stored one.
     *
     * @param key the key
     * @return the value
     */
    public Optional<String> get(String key) {
        Optional<String> preset = preset(key);
        return preset.isPresent() ? preset : stored(key);
    }

    /**
     * Writes values to the bootstrap file. Preset keys are left out: the preset wins anyway, and a
     * secret set by environment must not land on disk.
     *
     * @param values the values
     */
    public void store(Map<String, String> values) {
        TreeMap<String, String> kept = new TreeMap<>();

        for (Map.Entry<String, String> e : values.entrySet()) {
            if (!isPreset(e.getKey())) {
                kept.put(e.getKey(), e.getValue());
            }
        }

        if (!kept.isEmpty()) {
            file.putAll(kept);
        }
    }
}
