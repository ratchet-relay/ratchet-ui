package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.model.user.Registration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The authentication step's output (the login methods are under {@code /api/setup/login-methods}).
 * {@code localAccounts}: whether local accounts are on, so whether the verification question
 * applies. {@code sources} gives the source of {@code allowedDomains} and {@code
 * localEmailVerification} ({@code built-in}, {@code property} or {@code admin}); {@code defaults}
 * what each falls back to on a reset.
 */
public record AuthenticationResponse(
        List<String> allowedDomains,
        boolean localEmailVerification,
        boolean localAccounts,
        Map<String, String> sources,
        Map<String, Object> defaults) {

    public static AuthenticationResponse of(Registration r, boolean localAccounts) {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("allowedDomains", r.allowedDomainsSetting().source().id());
        sources.put("localEmailVerification", r.localEmailVerificationSetting().source().id());
        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put(
                "allowedDomains",
                r.allowedDomainsSetting().fallback().orElseGet(AllowedDomains::any).domains());
        defaults.put(
                "localEmailVerification",
                r.localEmailVerificationSetting().fallback().orElse(false));
        return new AuthenticationResponse(
                r.allowedDomains().domains(),
                r.localEmailVerification(),
                localAccounts,
                sources,
                defaults);
    }
}
