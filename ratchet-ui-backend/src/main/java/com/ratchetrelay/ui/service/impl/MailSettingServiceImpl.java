package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.config.SmtpPreset;
import com.ratchetrelay.ui.crypto.Keyring;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.mail.SmtpSecurity;
import com.ratchetrelay.ui.model.mail.SmtpSettings;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.MailSettingService;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;

/**
 * The {@link MailSettingService}. The preset is read and checked at start: a bad one stops the
 * start.
 *
 * <ul>
 *   <li>{@code ratchet.ui.smtp.host|port|security|user-name|password|from}: mail on, through this
 *       server
 *   <li>{@code ratchet.ui.smtp.enabled=false}: no mail
 * </ul>
 */
public final class MailSettingServiceImpl implements MailSettingService {

    /** The prefix of the presets. */
    public static final String PREFIX = "ratchet.ui.smtp";

    static final String ENABLED = "smtp.enabled";
    static final String HOST = "smtp.host";
    static final String PORT = "smtp.port";
    static final String SECURITY = "smtp.security";
    static final String USER_NAME = "smtp.user-name";
    static final String PASSWORD = "smtp.password";
    static final String FROM = "smtp.from";
    private static final String PASSWORD_CONTEXT = "setting:" + PASSWORD;

    private final Database database;
    private final SettingRepository settings;
    private final Keyring keyring;
    private final AuditService audit;
    private final boolean preset;
    private final Boolean presetEnabled;
    private final SmtpSettings presetSettings;

    /**
     * @param environment the environment (the preset)
     * @param database the database
     * @param settings the setting table
     * @param keyring seals the password
     * @param audit the audit log
     * @throws IllegalStateException when the preset is not valid (the start stops)
     */
    public MailSettingServiceImpl(
            Environment environment,
            Database database,
            SettingRepository settings,
            Keyring keyring,
            AuditService audit) {
        this.database = database;
        this.settings = settings;
        this.keyring = keyring;
        this.audit = audit;
        SmtpPreset p =
                Binder.get(environment).bind(PREFIX, Bindable.of(SmtpPreset.class)).orElse(null);
        boolean hostGiven = p != null && p.host() != null && !p.host().isBlank();

        if (p == null
                || (!hostGiven
                        && p.enabled() == null
                        && p.from() == null
                        && p.userName() == null
                        && p.password() == null
                        && p.port() == null
                        && p.security() == null)) {
            this.preset = false;
            this.presetEnabled = null;
            this.presetSettings = null;
        } else if (!hostGiven && Boolean.FALSE.equals(p.enabled())) {
            this.preset = true;
            this.presetEnabled = false;
            this.presetSettings = null;
        } else {
            try {
                this.presetSettings =
                        SmtpSettings.builder()
                                .host(p.host())
                                .port(p.port())
                                .security(
                                        p.security() == null
                                                ? null
                                                : SmtpSecurity.fromId(p.security()))
                                .userName(p.userName())
                                .password(p.password())
                                .from(p.from())
                                .build();
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException(
                        "Cannot start: " + PREFIX + ": " + e.getMessage(), e);
            }

            this.preset = true;
            this.presetEnabled = !Boolean.FALSE.equals(p.enabled());
        }
    }

    @Override
    public Optional<Boolean> enabled() {
        if (preset) {
            return Optional.of(presetEnabled);
        }

        if (!database.isOpen()) {
            return Optional.empty();
        }

        return settings.get(ENABLED).map(Boolean::valueOf);
    }

    @Override
    public Optional<SmtpSettings> current() {
        return enabled().orElse(false) ? stored() : Optional.empty();
    }

    @Override
    public Optional<SmtpSettings> stored() {
        if (preset) {
            return Optional.ofNullable(presetSettings);
        }

        if (!database.isOpen()) {
            return Optional.empty();
        }

        Map<String, String> all = settings.all();

        if (all.get(HOST) == null) {
            return Optional.empty();
        }

        String sealed = all.get(PASSWORD);
        String password =
                sealed == null
                        ? null
                        : new String(
                                keyring.open(Base64.getDecoder().decode(sealed), PASSWORD_CONTEXT),
                                StandardCharsets.UTF_8);
        return Optional.of(
                SmtpSettings.builder()
                        .host(all.get(HOST))
                        .port(Integer.valueOf(all.get(PORT)))
                        .security(SmtpSecurity.fromId(all.get(SECURITY)))
                        .userName(all.get(USER_NAME))
                        .password(password)
                        .from(all.get(FROM))
                        .build());
    }

    @Override
    public boolean isPreset() {
        return preset;
    }

    @Override
    public void save(SmtpSettings s) {
        requireNotPreset();
        database.inTransaction(() -> {
            Optional<SmtpSettings> before = stored();
            settings.put(ENABLED, "true");
            settings.put(HOST, s.host());
            settings.put(PORT, Integer.toString(s.port()));
            settings.put(SECURITY, s.security().id());
            settings.put(FROM, s.from());

            if (s.userName().isPresent()) {
                settings.put(USER_NAME, s.userName().get());
                settings.put(
                        PASSWORD,
                        Base64.getEncoder()
                                .encodeToString(
                                        keyring.seal(
                                                s.password()
                                                        .orElseThrow()
                                                        .getBytes(StandardCharsets.UTF_8),
                                                PASSWORD_CONTEXT)));
            } else {
                settings.remove(USER_NAME);
                settings.remove(PASSWORD);
            }

            boolean passwordChanged =
                    !Objects.equals(
                            before.flatMap(SmtpSettings::password).orElse(null),
                            s.password().orElse(null));
            audit.record(
                    AuditEvent.builder("settings.smtp", AuditOutcome.OK)
                            .target("smtp")
                            .detail("enabled", "true")
                            .detail("host", s.host())
                            .detail("port", Integer.toString(s.port()))
                            .detail("security", s.security().id())
                            .detail("from", s.from())
                            .detail("user-name", s.userName().orElse(null))
                            .detail("password-changed", Boolean.toString(passwordChanged))
                            .build());
            return null;
        });
    }

    @Override
    public void turnOff() {
        requireNotPreset();
        database.inTransaction(() -> {
            settings.put(ENABLED, "false");
            audit.record(
                    AuditEvent.builder("settings.smtp", AuditOutcome.OK)
                            .target("smtp")
                            .detail("enabled", "false")
                            .build());
            return null;
        });
    }

    private void requireNotPreset() {
        if (preset) {
            throw new RefusedException(RefusedException.Reason.PRESET, "set by " + PREFIX + ".*");
        }
    }
}
