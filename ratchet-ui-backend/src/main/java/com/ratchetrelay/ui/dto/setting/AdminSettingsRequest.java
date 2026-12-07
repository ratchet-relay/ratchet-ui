package com.ratchetrelay.ui.dto.setting;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * {@code PUT /api/admin/settings} input; a field left out stays. {@code reset} names fields whose
 * stored value is deleted (the property applies again, else the built-in default); a field both
 * given and reset is refused.
 */
public record AdminSettingsRequest(
    @Nullable String registrationMode,
    @Nullable Boolean localEmailVerification,
    @Nullable Boolean recoveryClearAdminsDefault,
    @Nullable Integer auditRetentionDays,
    @Nullable Long clusterIdleCloseSeconds,
    @Nullable Long rightsCacheSeconds,
    @Nullable Long adminProofHours,
    @Nullable Long sessionCertMinutes,
    @Nullable Long issuerBannerDays,
    @Nullable List<String> reset) {}
