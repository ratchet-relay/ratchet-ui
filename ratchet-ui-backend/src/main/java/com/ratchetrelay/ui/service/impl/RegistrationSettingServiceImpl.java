package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.setting.SettingValue;
import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.model.user.Registration;
import com.ratchetrelay.ui.model.user.RegistrationMode;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.RegistrationSettingService;
import com.ratchetrelay.ui.support.SettingAudits;
import java.util.List;
import java.util.Optional;

/**
 * The {@link RegistrationSettingService}: the properties read at start (a bad one stops it), the
 * stored values in the {@code setting} table, read at each use.
 */
public final class RegistrationSettingServiceImpl implements RegistrationSettingService {

    /** The mode property. */
    public static final String MODE_PROPERTY = RatchetUiConfiguration.PREFIX + ".registration.mode";

    /** The domains property. */
    public static final String DOMAINS_PROPERTY =
            RatchetUiConfiguration.PREFIX + ".allowed-domains";

    private static final String ACTION = "settings.registration";
    private static final String TARGET = "registration";

    private final RegistrationMode propertyMode;
    private final AllowedDomains propertyDomains;
    private final Database database;
    private final SettingRepository settings;
    private final AuditService audit;

    /**
     * @param ui the properties (the defaults admins override)
     * @param database the database
     * @param settings the setting table
     * @param audit the audit log
     * @throws IllegalStateException when a property is not valid
     */
    public RegistrationSettingServiceImpl(
            RatchetUiConfiguration ui,
            Database database,
            SettingRepository settings,
            AuditService audit) {
        this.database = database;
        this.settings = settings;
        this.audit = audit;

        try {
            String mode = ui.registration().mode();
            this.propertyMode =
                    mode == null || mode.isBlank() ? null : RegistrationMode.fromId(mode.strip());
            List<String> domains = ui.allowedDomains();
            this.propertyDomains = domains != null ? AllowedDomains.of(domains) : null;
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "Cannot start: "
                            + MODE_PROPERTY
                            + " or "
                            + DOMAINS_PROPERTY
                            + ": "
                            + e.getMessage(),
                    e);
        }
    }

    @Override
    public Registration current() {
        return new Registration(modeSetting(), domainsSetting());
    }

    @Override
    public Registration set(RegistrationMode mode, AllowedDomains domains) {
        return database.inTransaction(() -> {
            SettingValue<RegistrationMode> modeBefore = modeSetting();

            if (mode == null && modeBefore.value().isEmpty()) {
                throw new RefusedException(
                        RefusedException.Reason.INVALID, "mode is needed: open or approval");
            }

            if (mode != null && !modeBefore.value().equals(Optional.of(mode))) {
                settings.put(MODE, mode.id());
                audit.record(
                        SettingAudits.event(
                                ACTION,
                                TARGET,
                                MODE,
                                modeBefore,
                                modeSetting(),
                                false,
                                RegistrationMode::id));
            }

            SettingValue<AllowedDomains> domainsBefore = domainsSetting();

            if (domains != null && !domainsBefore.value().orElseThrow().equals(domains)) {
                settings.put(DOMAINS, domains.format());
                audit.record(
                        SettingAudits.event(
                                ACTION,
                                TARGET,
                                DOMAINS,
                                domainsBefore,
                                domainsSetting(),
                                false,
                                RegistrationSettingServiceImpl::format));
            }

            return current();
        });
    }

    @Override
    public Registration resetMode() {
        return database.inTransaction(() -> {
            SettingValue<RegistrationMode> before = modeSetting();

            if (before.isStored()) {
                if (before.fallback().isEmpty()) {
                    throw new RefusedException(
                            RefusedException.Reason.STATE,
                            "no default to fall back to: "
                                    + MODE_PROPERTY
                                    + " is not set, so choose open or approval");
                }

                settings.remove(MODE);
                audit.record(
                        SettingAudits.event(
                                ACTION,
                                TARGET,
                                MODE,
                                before,
                                modeSetting(),
                                true,
                                RegistrationMode::id));
            }

            return current();
        });
    }

    @Override
    public Registration resetDomains() {
        return database.inTransaction(() -> {
            SettingValue<AllowedDomains> before = domainsSetting();

            if (before.isStored()) {
                settings.remove(DOMAINS);
                audit.record(
                        SettingAudits.event(
                                ACTION,
                                TARGET,
                                DOMAINS,
                                before,
                                domainsSetting(),
                                true,
                                RegistrationSettingServiceImpl::format));
            }

            return current();
        });
    }

    private SettingValue<RegistrationMode> modeSetting() {
        RegistrationMode stored = settings.get(MODE).map(RegistrationMode::fromId).orElse(null);
        return SettingValue.of(stored, propertyMode, null);
    }

    private SettingValue<AllowedDomains> domainsSetting() {
        AllowedDomains stored = settings.get(DOMAINS).map(AllowedDomains::parse).orElse(null);
        return SettingValue.of(stored, propertyDomains, AllowedDomains.any());
    }

    private static String format(AllowedDomains domains) {
        return domains.allowsAny() ? "any" : domains.format();
    }
}
