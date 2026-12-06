package com.ratchetrelay.ui.dto.setting;

/** {@code PUT /api/admin/settings} input; a field left out stays. */
public record AdminSettingsRequest(
        String registrationMode,
        Boolean recoveryClearAdminsDefault,
        Integer auditRetentionDays,
        Long clusterIdleCloseSeconds,
        Long rightsCacheSeconds,
        Long adminProofHours,
        Long certExpiryWarningDays) {}
