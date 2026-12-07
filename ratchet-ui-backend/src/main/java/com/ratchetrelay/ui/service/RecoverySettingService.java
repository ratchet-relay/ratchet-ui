package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.model.setting.SettingValue;

/**
 * Whether recovery offers to clear the UI admins by default (the wizard's recovery step): the value
 * stored by the wizard or an admin, else the property {@code
 * ratchet.ui.recovery.clear-admins-default}, else none. Changes and resets are audited.
 */
public interface RecoverySettingService {

    /** Where it is stored in the {@code setting} table. */
    String CLEAR_ADMINS_DEFAULT = "recovery.clear-admins-default";

    /**
     * The setting in effect.
     *
     * @return the value (none before the recovery step when no property gives one), its source and
     *     what a reset falls back to
     */
    SettingValue<Boolean> clearAdminsByDefault();

    /**
     * Stores it; a value equal to the one in force is no change (nothing stored).
     *
     * @param value the value
     */
    void setClearAdminsByDefault(boolean value);

    /**
     * Deletes the stored value: the property applies again. Nothing happens when none is stored.
     *
     * @throws com.ratchetrelay.ui.exception.RefusedException STATE when no property gives a value
     *     to fall back to
     */
    void reset();
}
