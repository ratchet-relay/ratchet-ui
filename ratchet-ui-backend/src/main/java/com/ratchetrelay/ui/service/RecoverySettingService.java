package com.ratchetrelay.ui.service;

import java.util.Optional;

/**
 * Whether recovery offers to clear the UI admins by default (wizard step 7). The property {@code
 * ratchet.ui.recovery.clear-admins-default} wins. Changes are audited.
 */
public interface RecoverySettingService {

    /** Where it is stored in the {@code setting} table. */
    String CLEAR_ADMINS_DEFAULT = "recovery.clear-admins-default";

    /**
     * The value in effect.
     *
     * @return the value, empty before step 7
     */
    Optional<Boolean> clearAdminsByDefault();

    /**
     * Whether a property sets it.
     *
     * @return true when preset
     */
    boolean isPreset();

    /**
     * Sets it.
     *
     * @param value the value
     * @throws com.ratchetrelay.ui.exception.RefusedException PRESET
     */
    void setClearAdminsByDefault(boolean value);
}
