package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.model.user.Registration;
import com.ratchetrelay.ui.model.user.RegistrationMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Step 6 output. {@code sources} gives the source of {@code mode} and {@code allowedDomains}
 * ({@code built-in}, {@code property} or {@code admin}); {@code defaults} what each falls back to
 * on a reset (null for a mode no property gives).
 */
public record RegistrationResponse(
        String mode,
        List<String> allowedDomains,
        Map<String, String> sources,
        Map<String, Object> defaults) {

    public static RegistrationResponse of(Registration r) {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("mode", r.modeSetting().source().id());
        sources.put("allowedDomains", r.allowedDomainsSetting().source().id());
        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("mode", r.modeSetting().fallback().map(RegistrationMode::id).orElse(null));
        defaults.put(
                "allowedDomains",
                r.allowedDomainsSetting().fallback().orElseGet(AllowedDomains::any).domains());
        return new RegistrationResponse(
                r.mode().map(RegistrationMode::id).orElse(null),
                r.allowedDomains().domains(),
                sources,
                defaults);
    }
}
