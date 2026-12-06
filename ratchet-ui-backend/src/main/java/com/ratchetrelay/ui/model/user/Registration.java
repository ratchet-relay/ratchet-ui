package com.ratchetrelay.ui.model.user;

import com.ratchetrelay.ui.model.setting.SettingValue;
import java.util.Optional;

/** The registration settings in effect (wizard step 6), each with its source. */
public final class Registration {

    private final SettingValue<RegistrationMode> mode;
    private final SettingValue<AllowedDomains> allowedDomains;

    /**
     * @param mode the mode (no value before it is set)
     * @param allowedDomains the allowed domains (always a value: any by default)
     */
    public Registration(
            SettingValue<RegistrationMode> mode, SettingValue<AllowedDomains> allowedDomains) {
        this.mode = mode;
        this.allowedDomains = allowedDomains;
    }

    /**
     * @return the mode, empty before step 6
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

    @Override
    public String toString() {
        return "Registration{"
                + mode().map(RegistrationMode::id).orElse("unset")
                + ", "
                + allowedDomains()
                + "}";
    }
}
