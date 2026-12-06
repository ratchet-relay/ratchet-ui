package com.ratchetrelay.ui.model.user;

import java.util.Optional;

/** The registration settings in effect (wizard step 6). */
public final class Registration {

    private final RegistrationMode mode;
    private final AllowedDomains allowedDomains;
    private final boolean modePreset;
    private final boolean domainsPreset;

    /**
     * @param mode the mode, or null before it is set
     * @param allowedDomains the allowed domains
     * @param modePreset whether a property sets the mode
     * @param domainsPreset whether a property sets the domains
     */
    public Registration(
            RegistrationMode mode,
            AllowedDomains allowedDomains,
            boolean modePreset,
            boolean domainsPreset) {
        this.mode = mode;
        this.allowedDomains = allowedDomains;
        this.modePreset = modePreset;
        this.domainsPreset = domainsPreset;
    }

    /**
     * @return the mode, empty before step 6
     */
    public Optional<RegistrationMode> mode() {
        return Optional.ofNullable(mode);
    }

    /**
     * @return the allowed domains
     */
    public AllowedDomains allowedDomains() {
        return allowedDomains;
    }

    /**
     * @return whether {@code ratchet.ui.registration.mode} sets the mode
     */
    public boolean modePreset() {
        return modePreset;
    }

    /**
     * @return whether {@code ratchet.ui.allowed-domains} sets the domains
     */
    public boolean domainsPreset() {
        return domainsPreset;
    }

    @Override
    public String toString() {
        return "Registration{" + (mode == null ? "unset" : mode.id()) + ", " + allowedDomains + "}";
    }
}
