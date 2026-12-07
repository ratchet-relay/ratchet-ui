package com.ratchetrelay.ui.dto.setting;

import java.util.Map;

/**
 * The settings in force. {@code sources} gives each field's source ({@code built-in}, {@code
 * property} or {@code admin}); {@code defaults} what each falls back to on a reset (the property,
 * else the built-in default; null where there is none).
 */
public record AdminSettingsResponse(
        String registrationMode,
        boolean localEmailVerification,
        Boolean recoveryClearAdminsDefault,
        int auditRetentionDays,
        long clusterIdleCloseSeconds,
        long rightsCacheSeconds,
        long adminProofHours,
        long sessionCertMinutes,
        long issuerBannerDays,
        Map<String, String> sources,
        Map<String, Object> defaults) {}
