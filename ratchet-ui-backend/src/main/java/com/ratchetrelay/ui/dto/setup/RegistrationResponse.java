package com.ratchetrelay.ui.dto.setup;

import com.ratchetrelay.ui.model.user.Registration;
import com.ratchetrelay.ui.model.user.RegistrationMode;
import java.util.List;

/** Step 6 output. */
public record RegistrationResponse(
        String mode,
        List<String> allowedDomains,
        boolean modePreset,
        boolean allowedDomainsPreset) {

    public static RegistrationResponse of(Registration r) {
        return new RegistrationResponse(
                r.mode().map(RegistrationMode::id).orElse(null),
                r.allowedDomains().domains(),
                r.modePreset(),
                r.domainsPreset());
    }
}
