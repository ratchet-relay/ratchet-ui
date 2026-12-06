package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.model.user.Registration;
import com.ratchetrelay.ui.model.user.RegistrationMode;

/**
 * Open registration or approval, and the allowed e-mail domains: the value stored by the wizard or
 * an admin, else the property ({@code ratchet.ui.registration.mode}; {@code
 * ratchet.ui.allowed-domains}, a list or one value with commas), else none for the mode and any for
 * the domains. Changes and resets are audited.
 */
public interface RegistrationSettingService {

    /** Where the mode is stored in the {@code setting} table. */
    String MODE = "registration.mode";

    /** Where the domains are stored in the {@code setting} table. */
    String DOMAINS = "registration.allowed-domains";

    /**
     * The settings in effect.
     *
     * @return the settings
     */
    Registration current();

    /**
     * Stores the values given; a value equal to the one in force is no change (nothing stored).
     *
     * @param mode the mode, or null to keep it (needed while none is in force)
     * @param domains the domains, or null to keep them
     * @return the settings in effect after
     * @throws com.ratchetrelay.ui.exception.RefusedException INVALID
     */
    Registration set(RegistrationMode mode, AllowedDomains domains);

    /**
     * Deletes the stored mode: the property applies again, else none. Nothing happens when none is
     * stored.
     *
     * @return the settings in effect after
     */
    Registration resetMode();

    /**
     * Deletes the stored domains: the property applies again, else any. Nothing happens when none
     * are stored.
     *
     * @return the settings in effect after
     */
    Registration resetDomains();
}
