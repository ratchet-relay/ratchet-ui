package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.setting.AccessSetting;
import com.ratchetrelay.ui.model.setting.SettingValue;
import com.ratchetrelay.ui.support.AccessTimes;
import java.util.Map;
import java.util.Set;

/**
 * The {@link AccessSetting}s: the value an admin stored in the {@code setting} table, else the
 * property ({@code ratchet.ui.<key>}), else the built-in default. Read at each use.
 */
public interface AccessSettingService {

    /**
     * @return the values in force
     */
    AccessTimes current();

    /**
     * @return each setting with its source and what a reset falls back to
     */
    Map<AccessSetting, SettingValue<Long>> settings();

    /**
     * Stores admins' values: every value is checked before any is saved; a value equal to the one
     * in force is no change (nothing stored, so a setting a property gives keeps following it).
     * Each change is audited.
     *
     * @param changes the new values, in each setting's unit
     * @return the values now in force
     * @throws RefusedException INVALID (out of bounds)
     */
    AccessTimes change(Map<AccessSetting, Long> changes);

    /**
     * Deletes stored values: the property applies again, else the built-in default. A setting with
     * nothing stored is left alone. Each reset is audited.
     *
     * @param resets the settings
     * @return the values now in force
     */
    AccessTimes reset(Set<AccessSetting> resets);
}
