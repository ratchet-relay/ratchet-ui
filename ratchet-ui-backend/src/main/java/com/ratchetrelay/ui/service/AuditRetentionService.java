package com.ratchetrelay.ui.service;

/**
 * How long audit events are kept ({@code audit.retention-days} in the {@code setting} table, 365 by
 * default), and the delete of older ones, run daily. Changes are audited.
 */
public interface AuditRetentionService {

    /** Where it is stored in the {@code setting} table. */
    String DAYS = "audit.retention-days";

    /** Days kept when nothing is set. */
    int DEFAULT_DAYS = 365;

    /** The fewest days that can be set. */
    int MIN_DAYS = 1;

    /** The most days that can be set (ten years). */
    int MAX_DAYS = 3650;

    /**
     * Days kept.
     *
     * @return the days; {@link #DEFAULT_DAYS} when not set or before the database exists
     */
    int days();

    /**
     * Sets the days kept; the next daily delete uses it.
     *
     * @param days {@link #MIN_DAYS} to {@link #MAX_DAYS}
     * @throws com.ratchetrelay.ui.exception.RefusedException INVALID
     */
    void setDays(int days);

    /**
     * Deletes the events older than the days kept, and records {@code audit.retention} when any
     * went.
     *
     * @return how many went; 0 before the database exists
     */
    int deleteExpired();
}
