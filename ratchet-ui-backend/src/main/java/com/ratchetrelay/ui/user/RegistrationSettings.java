package com.ratchetrelay.ui.user;

/**
 * Open registration or approval, and the allowed e-mail domains. Properties win: {@code
 * ratchet.ui.registration.mode} and {@code ratchet.ui.allowed-domains} (a list, or one value with
 * commas). Changes are audited.
 */
public interface RegistrationSettings {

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
     * @throws com.ratchetrelay.ui.api.RefusedException INVALID, or PRESET when a value given is set
     *     by a property
     */
    Registration set(RegistrationMode mode, AllowedDomains domains);
}
