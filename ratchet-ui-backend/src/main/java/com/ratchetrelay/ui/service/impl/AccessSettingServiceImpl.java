package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.setting.AccessSetting;
import com.ratchetrelay.ui.model.setting.SettingValue;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.service.AccessSettingService;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.support.AccessTimes;
import com.ratchetrelay.ui.support.SettingAudits;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

/**
 * The {@link AccessSettingService} over the {@code setting} table, read at each use (a sweep every
 * 30 s, a rights lookup, an admin check missing its cache), so every copy of the UI sees a change
 * at once. The properties are read once, at start.
 */
public final class AccessSettingServiceImpl implements AccessSettingService {

    private final Database database;
    private final SettingRepository settings;
    private final AuditService audit;
    private final Map<AccessSetting, Long> properties = new EnumMap<>(AccessSetting.class);

    /**
     * @param ui the properties (the defaults admins override)
     * @param database the database
     * @param settings the setting table
     * @param audit the audit log
     * @throws IllegalStateException when a property is not a whole number within its bounds
     */
    public AccessSettingServiceImpl(
            RatchetUiConfiguration ui,
            Database database,
            SettingRepository settings,
            AuditService audit) {
        this.database = database;
        this.settings = settings;
        this.audit = audit;

        for (AccessSetting s : AccessSetting.values()) {
            String value = ui.accessProperty(s);

            if (value != null && !value.isBlank()) {
                properties.put(s, parse(s, value.strip(), "Cannot start: " + s.property()));
            }
        }
    }

    @Override
    public AccessTimes current() {
        AccessTimes.Builder b = AccessTimes.builder();

        for (Map.Entry<AccessSetting, SettingValue<Long>> e : settings().entrySet()) {
            b.set(e.getKey(), e.getValue().value().orElseThrow());
        }

        return b.build();
    }

    @Override
    public Map<AccessSetting, SettingValue<Long>> settings() {
        Map<AccessSetting, SettingValue<Long>> out = new EnumMap<>(AccessSetting.class);

        for (AccessSetting s : AccessSetting.values()) {
            out.put(s, setting(s));
        }

        return out;
    }

    @Override
    public AccessTimes change(Map<AccessSetting, Long> changes) {
        for (Map.Entry<AccessSetting, Long> e : changes.entrySet()) {
            if (!e.getKey().allows(e.getValue())) {
                throw new RefusedException(
                        RefusedException.Reason.INVALID,
                        e.getKey().field() + " is " + e.getKey().range());
            }
        }

        database.inTransaction(() -> {
            for (Map.Entry<AccessSetting, Long> e : changes.entrySet()) {
                AccessSetting s = e.getKey();
                SettingValue<Long> before = setting(s);

                if (before.value().orElseThrow().equals(e.getValue())) {
                    continue;
                }

                settings.put(s.key(), Long.toString(e.getValue()));
                audit.record(
                        SettingAudits.event(
                                s.auditAction(),
                                "settings",
                                s.key(),
                                before,
                                setting(s),
                                false,
                                String::valueOf));
            }

            return null;
        });
        return current();
    }

    @Override
    public AccessTimes reset(Set<AccessSetting> resets) {
        database.inTransaction(() -> {
            for (AccessSetting s : resets) {
                SettingValue<Long> before = setting(s);

                if (!before.isStored()) {
                    continue;
                }

                settings.remove(s.key());
                audit.record(
                        SettingAudits.event(
                                s.auditAction(),
                                "settings",
                                s.key(),
                                before,
                                setting(s),
                                true,
                                String::valueOf));
            }

            return null;
        });
        return current();
    }

    private SettingValue<Long> setting(AccessSetting s) {
        Long stored =
                settings.get(s.key())
                        .map(v -> parse(s, v, "stored setting " + s.key()))
                        .orElse(null);
        return SettingValue.of(stored, properties.get(s), s.defaultValue());
    }

    private static long parse(AccessSetting setting, String value, String where) {
        long parsed;

        try {
            parsed = Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new IllegalStateException(where + " must be a whole number, " + setting.range());
        }

        if (!setting.allows(parsed)) {
            throw new IllegalStateException(where + " must be " + setting.range());
        }

        return parsed;
    }
}
