package com.ratchetrelay.ui.repository.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.repository.SettingRepository;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/** The {@link SettingRepository} over {@link Database#jdbc()}. */
public final class SettingRepositoryImpl implements SettingRepository {

    private final Database database;

    /**
     * @param database the database (opened later than this repository is made)
     */
    public SettingRepositoryImpl(Database database) {
        this.database = database;
    }

    @Override
    public Optional<String> get(String name) {
        return database.jdbc()
                .sql("SELECT setting_value FROM setting WHERE name = :name")
                .param("name", name)
                .query(String.class)
                .optional();
    }

    @Override
    public Map<String, String> all() {
        Map<String, String> out = new TreeMap<>();
        database.jdbc()
                .sql("SELECT name, setting_value FROM setting")
                .query(rs -> {
                    out.put(rs.getString("name"), rs.getString("setting_value"));
                });
        return out;
    }

    @Override
    public void put(String name, String value) {
        database.jdbc()
                .sql(
                        "INSERT INTO setting (name, setting_value) VALUES (:name, :value) "
                                + "ON CONFLICT (name) DO UPDATE SET setting_value = excluded.setting_value")
                .param("name", name)
                .param("value", value)
                .update();
    }

    @Override
    public void remove(String name) {
        database.jdbc().sql("DELETE FROM setting WHERE name = :name").param("name", name).update();
    }
}
