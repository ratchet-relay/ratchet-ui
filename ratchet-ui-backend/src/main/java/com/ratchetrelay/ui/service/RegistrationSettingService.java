package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.model.user.Registration;
import com.ratchetrelay.ui.model.user.RegistrationMode;

/**
 * Open registration or approval, and the allowed e-mail domains. Properties win: {@code
 * ratchet.ui.registration.mode} and {@code ratchet.ui.allowed-domains} (a list, or one value with
 * commas). Changes are audited.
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
     * Changes the settings.
     *
     * @param mode the mode, or null to keep it (needed while none is set)
     * @param domains the domains, or null to keep them
     * @return the settings in effect after
     * @throws com.ratchetrelay.ui.exception.RefusedException INVALID, or PRESET when a value given
     *     is set by a property
     */
    Registration set(RegistrationMode mode, AllowedDomains domains);
}
