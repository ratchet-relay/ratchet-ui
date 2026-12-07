package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.model.mail.SmtpSettings;
import java.util.Optional;

/**
 * Whether mail goes out, and through which SMTP server: a preset (properties or environment, kept
 * in memory; its password never reaches the database), else the {@code setting} table (the password
 * sealed with the master key). Changes come through {@link MailSetupService}, which checks them by
 * mail first.
 */
public interface MailSettingService {

    /**
     * Whether mail is on.
     *
     * @return true or false once decided (the wizard's SMTP step); empty before
     */
    Optional<Boolean> enabled();

    /**
     * The server mail goes out through, when mail is on.
     *
     * @return the settings; empty when mail is off or not decided
     */
    Optional<SmtpSettings> current();

    /**
     * The settings kept, on or off: turning mail off keeps them.
     *
     * @return the settings, empty when none were ever saved
     */
    Optional<SmtpSettings> stored();

    /**
     * Whether a property or environment variable sets mail (the UI does not change it).
     *
     * @return true for a preset
     */
    boolean isPreset();

    /**
     * Turns mail on with these settings (already checked by mail). Audited.
     *
     * @param settings the settings
     * @throws com.ratchetrelay.ui.exception.RefusedException PRESET
     */
    void save(SmtpSettings settings);

    /**
     * Turns mail off, keeping the settings. Audited.
     *
     * @throws com.ratchetrelay.ui.exception.RefusedException PRESET
     */
    void turnOff();
}
