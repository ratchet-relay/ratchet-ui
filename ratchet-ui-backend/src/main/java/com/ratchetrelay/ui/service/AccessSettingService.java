package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.setting.AccessSetting;
import com.ratchetrelay.ui.support.AccessTimes;
import java.util.Map;
import java.util.Set;

/**
 * The {@link AccessSetting}s: a property ({@code ratchet.ui.<key>}) presets one, which then cannot
 * be changed here; else the value in the {@code setting} table, else the default.
 */
public interface AccessSettingService {

    /**
     * @return the values in force (the defaults, or the presets, before the database is open)
     */
    AccessTimes current();

    /**
     * @return the settings a property sets
     */
    Set<AccessSetting> presets();

    /**
     * Changes settings: every value is checked before any is saved; each change is audited. A
     * preset may be repeated, not changed.
     *
     * @param changes the new values, in each setting's unit
     * @return the values now in force
     * @throws RefusedException INVALID (out of bounds), PRESET
     */
    AccessTimes change(Map<AccessSetting, Long> changes);
}
