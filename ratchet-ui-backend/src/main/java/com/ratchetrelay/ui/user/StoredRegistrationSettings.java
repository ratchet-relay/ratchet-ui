package com.ratchetrelay.ui.user;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.audit.AuditEvent;
import com.ratchetrelay.ui.audit.AuditLog;
import com.ratchetrelay.ui.audit.AuditOutcome;
import com.ratchetrelay.ui.store.Database;
import com.ratchetrelay.ui.store.SettingRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.boot.context.properties.bind.BindResult;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;

/**
 * The {@link RegistrationSettings}: presets read at start (a bad one stops it), the rest in the
 * {@code setting} table.
 */
public final class StoredRegistrationSettings implements RegistrationSettings {

    /** The mode property. */
    public static final String MODE_PROPERTY = "ratchet.ui.registration.mode";

    /** The domains property. */
    public static final String DOMAINS_PROPERTY = "ratchet.ui.allowed-domains";

    private final RegistrationMode presetMode;
    private final AllowedDomains presetDomains;
    private final Database database;
    private final SettingRepository settings;
    private final AuditLog audit;

    /**
     * @param environment the environment (the presets)
     * @param database the database
     * @param settings the setting table
     * @param audit the audit log
     * @throws IllegalStateException when a preset is not valid
     */
    public StoredRegistrationSettings(
            Environment environment,
            Database database,
            SettingRepository settings,
            AuditLog audit) {
        this.database = database;
        this.settings = settings;
        this.audit = audit;

        try {
            String mode = environment.getProperty(MODE_PROPERTY);
            this.presetMode =
                    mode == null || mode.isBlank() ? null : RegistrationMode.fromId(mode.strip());
            BindResult<List<String>> domains =
                    Binder.get(environment).bind(DOMAINS_PROPERTY, Bindable.listOf(String.class));
            this.presetDomains = domains.isBound() ? AllowedDomains.of(domains.get()) : null;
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
        RegistrationMode mode = presetMode;
        AllowedDomains domains = presetDomains;

        if (database.isOpen()) {
            if (mode == null) {
                mode = settings.get(MODE).map(RegistrationMode::fromId).orElse(null);
            }

            if (domains == null) {
                domains = settings.get(DOMAINS).map(AllowedDomains::parse).orElse(null);
            }
        }

        return new Registration(
                mode,
                domains == null ? AllowedDomains.any() : domains,
                presetMode != null,
                presetDomains != null);
    }

    @Override
    public Registration set(RegistrationMode mode, AllowedDomains domains) {
        if (mode != null && presetMode != null && mode != presetMode) {
            throw new RefusedException(
                    RefusedException.Reason.PRESET,
                    "the registration mode is set by " + MODE_PROPERTY);
        }

        if (domains != null && presetDomains != null && !domains.equals(presetDomains)) {
            throw new RefusedException(
                    RefusedException.Reason.PRESET,
                    "the allowed domains are set by " + DOMAINS_PROPERTY);
        }

        Registration before = current();

        if (mode == null && before.mode().isEmpty()) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID, "mode is needed: open or approval");
        }

        Optional<RegistrationMode> newMode =
                presetMode == null ? Optional.ofNullable(mode) : Optional.empty();
        Optional<AllowedDomains> newDomains =
                presetDomains == null ? Optional.ofNullable(domains) : Optional.empty();
        database.inTransaction(() -> {
            newMode.ifPresent(m -> settings.put(MODE, m.id()));
            newDomains.ifPresent(d -> settings.put(DOMAINS, d.format()));
            Registration after = current();
            audit.record(
                    AuditEvent.builder("settings.registration", AuditOutcome.OK)
                            .target("registration")
                            .detail("mode", after.mode().map(RegistrationMode::id).orElse(null))
                            .detail(
                                    "allowed-domains",
                                    after.allowedDomains().allowsAny()
                                            ? "any"
                                            : after.allowedDomains().format())
                            .build());
            return null;
        });
        return current();
    }
}
