package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.model.user.Registration;
import com.ratchetrelay.ui.model.user.RegistrationMode;

/**
 * Open registration or approval, the allowed e-mail domains, and whether local accounts need a
 * confirmed e-mail address: the value stored by the wizard or an admin, else the property ({@code
 * ratchet.ui.registration.mode}; {@code ratchet.ui.allowed-domains}, a list or one value with
 * commas; {@code ratchet.ui.registration.local-email-verification}), else none for the mode, any
 * for the domains and off for the verification. Changes and resets are audited.
 */
public interface RegistrationSettingService {

    /** Where the mode is stored in the {@code setting} table. */
    String MODE = "registration.mode";

    /** Where the domains are stored in the {@code setting} table. */
    String DOMAINS = "registration.allowed-domains";

    /** Where the verification setting is stored in the {@code setting} table. */
    String LOCAL_EMAIL_VERIFICATION = "registration.local-email-verification";

    /**
     * The settings in effect.
     *
     * @return the settings
     */
    Registration current();

    /**
     * Stores the values given; a value equal to the one in force is no change (nothing stored).
     *
     * @param mode the mode, or null to keep it
     * @param domains the domains, or null to keep them
     * @return the settings in effect after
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

    /**
     * Turns the verification for local accounts on or off; a value equal to the one in force is no
     * change. Turning it on is refused while mail is off (not decided yet is allowed: in the wizard
     * the SMTP step comes after this one, and cannot then turn mail off).
     *
     * @param on whether local accounts need a confirmed address
     * @return the settings in effect after
     * @throws com.ratchetrelay.ui.exception.RefusedException NOT_AVAILABLE (mail is off)
     */
    Registration setLocalEmailVerification(boolean on);

    /**
     * Deletes the stored verification setting: the property applies again, else off. Nothing
     * happens when none is stored. A property that turns it on is refused while mail is off.
     *
     * @return the settings in effect after
     * @throws com.ratchetrelay.ui.exception.RefusedException NOT_AVAILABLE (the property turns it
     *     on and mail is off)
     */
    Registration resetLocalEmailVerification();

    /**
     * Whether local accounts need a confirmed address now: the setting is on and the local login
     * method is enabled.
     *
     * @return true when required
     */
    boolean localEmailVerificationRequired();

    /**
     * What a reset of the verification setting would leave in force.
     *
     * @return the property's value, else off
     */
    boolean localEmailVerificationFallback();
}
