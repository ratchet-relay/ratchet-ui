package com.ratchetrelay.ui.connect;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.audit.AuditEvent;
import com.ratchetrelay.ui.audit.AuditLog;
import com.ratchetrelay.ui.audit.AuditOutcome;
import com.ratchetrelay.ui.store.Database;
import com.ratchetrelay.ui.store.SettingRepository;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.core.env.Environment;

/**
 * The {@link AccessSettings} over the {@code setting} table, read at each use (a sweep every 30 s,
 * a rights lookup, an admin check missing its cache), so every copy of the UI sees a change at
 * once.
 */
public final class StoredAccessSettings implements AccessSettings {

    private final Database database;
    private final SettingRepository settings;
    private final AuditLog audit;
    private final Map<AccessSetting, Long> presets = new EnumMap<>(AccessSetting.class);

    /**
     * @param environment the environment (the presets)
     * @param database the database
     * @param settings the setting table
     * @param audit the audit log
     * @throws IllegalStateException when a preset is not a whole number within its bounds
     */
    public StoredAccessSettings(
            Environment environment,
            Database database,
            SettingRepository settings,
            AuditLog audit) {
        this.database = database;
        this.settings = settings;
        this.audit = audit;

        for (AccessSetting s : AccessSetting.values()) {
            String value = environment.getProperty(s.property());

            if (value != null && !value.isBlank()) {
                presets.put(s, parse(s, value.strip(), "Cannot start: " + s.property()));
            }
        }
    }

    @Override
    public AccessTimes current() {
        AccessTimes.Builder b = AccessTimes.builder();

        if (database.isOpen()) {
            for (AccessSetting s : AccessSetting.values()) {
                Optional<String> stored = settings.get(s.key());

                if (stored.isPresent()) {
                    b.set(s, parse(s, stored.get(), "stored setting " + s.key()));
                }
            }
        }

        return withPresets(b).build();
    }

    @Override
    public Set<AccessSetting> presets() {
        return presets.isEmpty() ? Set.of() : EnumSet.copyOf(presets.keySet());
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

        AccessTimes now = current();
        Map<AccessSetting, Long> changed = new EnumMap<>(AccessSetting.class);

        for (Map.Entry<AccessSetting, Long> e : changes.entrySet()) {
            if (now.value(e.getKey()) == e.getValue()) {
                continue;
            }

            if (presets.containsKey(e.getKey())) {
                throw new RefusedException(
                        RefusedException.Reason.PRESET,
                        e.getKey().field() + " is set by " + e.getKey().property());
            }

            changed.put(e.getKey(), e.getValue());
        }

        if (!changed.isEmpty()) {
            database.inTransaction(() -> {
                for (Map.Entry<AccessSetting, Long> e : changed.entrySet()) {
                    settings.put(e.getKey().key(), Long.toString(e.getValue()));
                    audit.record(
                            AuditEvent.builder(e.getKey().auditAction(), AuditOutcome.OK)
                                    .target("settings")
                                    .detail(e.getKey().key(), Long.toString(e.getValue()))
                                    .build());
                }

                return null;
            });
        }

        return current();
    }

    private AccessTimes.Builder withPresets(AccessTimes.Builder b) {
        for (Map.Entry<AccessSetting, Long> e : presets.entrySet()) {
            b.set(e.getKey(), e.getValue());
        }

        return b;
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
