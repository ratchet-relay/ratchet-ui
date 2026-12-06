package com.ratchetrelay.ui.dto.setting;

import java.util.List;

/** The settings; {@code presets} names the fields properties set. */
public record AdminSettingsResponse(
        String registrationMode,
        Boolean recoveryClearAdminsDefault,
        int auditRetentionDays,
        long clusterIdleCloseSeconds,
        long rightsCacheSeconds,
        long adminProofHours,
        long certExpiryWarningDays,
        List<String> presets) {}
