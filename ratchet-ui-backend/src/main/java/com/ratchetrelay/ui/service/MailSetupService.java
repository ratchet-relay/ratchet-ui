package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.SmtpFailedException;
import com.ratchetrelay.ui.model.mail.SmtpSettings;
import java.time.Instant;
import java.util.Optional;

/**
 * Turning mail on or off (the wizard's SMTP step, then {@code /api/admin/smtp}). New settings count
 * only once they delivered a mail: {@link #start} sends a code with them, {@link #confirm} takes
 * the code back and saves them. Until then the settings in use stay. One check waits at a time (a
 * new one replaces it); it lives in memory only, for 30 minutes, and five wrong codes end it.
 */
public interface MailSetupService {

    /**
     * Sends a code with new settings, now (not queued). At most five a minute per client.
     *
     * @param settings the new settings
     * @param to where the code goes
     * @param owner who may confirm (the session's id)
     * @param client the client address
     * @return when the code stops working
     * @throws SmtpFailedException when the mail could not be sent
     * @throws com.ratchetrelay.ui.exception.RefusedException PRESET, INVALID (the address)
     * @throws com.ratchetrelay.ui.exception.SignInRefusedException LIMITED
     */
    Instant start(SmtpSettings settings, String to, String owner, String client);

    /**
     * Takes the code back and turns mail on with the settings it went out with.
     *
     * @param code the code from the mail
     * @param owner who confirms (the session's id); must be who started
     * @throws com.ratchetrelay.ui.exception.RefusedException STATE (no check waits), CODE_WRONG
     */
    void confirm(String code, String owner);

    /**
     * Turns mail off (the stored settings stay); ends a waiting check. Refused while local accounts
     * must confirm their address (the setting is on).
     *
     * @throws com.ratchetrelay.ui.exception.RefusedException PRESET, or STATE (the verification
     *     setting is on)
     */
    void turnOff();

    /**
     * Where a waiting check of this owner's went.
     *
     * @param owner the session's id
     * @return the address, empty when none waits for this owner
     */
    Optional<String> pendingTo(String owner);
}
