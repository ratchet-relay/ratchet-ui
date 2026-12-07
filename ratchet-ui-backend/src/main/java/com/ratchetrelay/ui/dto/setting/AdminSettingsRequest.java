package com.ratchetrelay.ui.dto.setting;

import java.util.List;

/**
 * {@code PUT /api/admin/settings} input; a field left out stays. {@code reset} names fields whose
 * stored value is deleted (the property applies again, else the built-in default); a field both
 * given and reset is refused.
 */
public record AdminSettingsRequest(
        String registrationMode,
        Boolean localEmailVerification,
        Boolean recoveryClearAdminsDefault,
        Integer auditRetentionDays,
        Long clusterIdleCloseSeconds,
        Long rightsCacheSeconds,
        Long adminProofHours,
        Long sessionCertMinutes,
        Long issuerBannerDays,
        List<String> reset) {}
