package com.ratchetrelay.ui.dto.setting;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ratchetrelay.ui.model.setting.SettingValue;
import com.ratchetrelay.ui.model.user.AllowedDomains;
import java.util.List;

/**
 * The allowed domains (empty: any), their source ({@code built-in}, {@code property} or {@code
 * admin}) and what a reset falls back to ({@code default}).
 */
public record AllowedDomainsResponse(
        List<String> allowedDomains,
        String source,
        @JsonProperty("default") List<String> defaultDomains) {

    public static AllowedDomainsResponse of(SettingValue<AllowedDomains> s) {
        return new AllowedDomainsResponse(
                s.value().orElseGet(AllowedDomains::any).domains(),
                s.source().id(),
                s.fallback().orElseGet(AllowedDomains::any).domains());
    }
}
