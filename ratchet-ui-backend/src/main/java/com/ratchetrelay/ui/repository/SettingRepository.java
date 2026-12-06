package com.ratchetrelay.ui.repository;

import java.util.Map;
import java.util.Optional;

/** The {@code setting} table: UI settings by name, as text. */
public interface SettingRepository {

    /**
     * One setting.
     *
     * @param name the name
     * @return its value, empty when not set
     */
    Optional<String> get(String name);

    /**
     * Every setting.
     *
     * @return the settings by name, sorted
     */
    Map<String, String> all();

    /**
     * Sets a setting, replacing any value.
     *
     * @param name the name
     * @param value the value
     */
    void put(String name, String value);

    /**
     * Removes a setting.
     *
     * @param name the name
     */
    void remove(String name);
}
