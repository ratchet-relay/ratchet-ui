package com.ratchetrelay.ui.service;

import com.ratchetrelay.ui.model.setting.SettingValue;

/**
 * How long audit events are kept: the days an admin stored ({@code audit.retention-days} in the
 * {@code setting} table), else the property {@code ratchet.ui.audit.retention-days}, else 365; and
 * the delete of older ones, run daily. Changes and resets are audited.
 */
public interface AuditRetentionService {

    /** Where it is stored in the {@code setting} table. */
    String DAYS = "audit.retention-days";

    /** Days kept when neither an admin nor a property sets it. */
    int DEFAULT_DAYS = 365;

    /** The fewest days that can be set. */
    int MIN_DAYS = 1;

    /** The most days that can be set (ten years). */
    int MAX_DAYS = 3650;

    /**
     * Days kept.
     *
     * @return the days in force
     */
    int days();

    /**
     * The days kept with their source.
     *
     * @return the setting, its source and what a reset falls back to
     */
    SettingValue<Integer> daysSetting();

    /**
     * Stores the days kept; the next daily delete uses them. A value equal to the one in force is
     * no change (nothing stored).
     *
     * @param days {@link #MIN_DAYS} to {@link #MAX_DAYS}
     * @throws com.ratchetrelay.ui.exception.RefusedException INVALID
     */
    void setDays(int days);

    /** Deletes the stored days: the property applies again, else 365. Nothing when none stored. */
    void resetDays();

    /**
     * Deletes the events older than the days kept, and records {@code audit.retention} when any
     * went.
     *
     * @return how many went
     */
    int deleteExpired();
}
