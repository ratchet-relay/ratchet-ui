package com.ratchetrelay.ui.model.user;

import com.ratchetrelay.ui.model.setting.SettingValue;
import java.util.Optional;

/**
 * The registration settings in effect (the wizard's authentication and registration steps), each
 * with its source.
 */
public final class Registration {

    private final SettingValue<RegistrationMode> mode;
    private final SettingValue<AllowedDomains> allowedDomains;
    private final SettingValue<Boolean> localEmailVerification;

    /**
     * @param mode the mode (no value before it is set)
     * @param allowedDomains the allowed domains (always a value: any by default)
     * @param localEmailVerification whether local accounts need a confirmed address (always a
     *     value: off by default)
     */
    public Registration(
            SettingValue<RegistrationMode> mode,
            SettingValue<AllowedDomains> allowedDomains,
            SettingValue<Boolean> localEmailVerification) {
        this.mode = mode;
        this.allowedDomains = allowedDomains;
        this.localEmailVerification = localEmailVerification;
    }

    /**
     * @return the mode, empty before the registration step
     */
    public Optional<RegistrationMode> mode() {
        return mode.value();
    }

    /**
     * @return the allowed domains
     */
    public AllowedDomains allowedDomains() {
        return allowedDomains.value().orElseGet(AllowedDomains::any);
    }

    /**
     * @return the mode with its source and what a reset falls back to ({@code
     *     ratchet.ui.registration.mode}, else none)
     */
    public SettingValue<RegistrationMode> modeSetting() {
        return mode;
    }

    /**
     * @return the domains with their source and what a reset falls back to ({@code
     *     ratchet.ui.allowed-domains}, else any)
     */
    public SettingValue<AllowedDomains> allowedDomainsSetting() {
        return allowedDomains;
    }

    /**
     * The setting as stored or given, whether or not local accounts are on.
     *
     * @return true when local accounts need a confirmed address
     */
    public boolean localEmailVerification() {
        return localEmailVerification.value().orElse(false);
    }

    /**
     * @return the setting with its source and what a reset falls back to ({@code
     *     ratchet.ui.registration.local-email-verification}, else off)
     */
    public SettingValue<Boolean> localEmailVerificationSetting() {
        return localEmailVerification;
    }

    @Override
    public String toString() {
        return "Registration{"
                + mode().map(RegistrationMode::id).orElse("unset")
                + ", "
                + allowedDomains()
                + ", localEmailVerification="
                + localEmailVerification()
                + "}";
    }
}
