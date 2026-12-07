package com.ratchetrelay.ui.dto.setup;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The authentication step's input; a field left out stays. {@code allowedDomains}: empty for any.
 * {@code localEmailVerification}: whether local accounts need a confirmed address (needs mail on).
 */
public record AuthenticationRequest(
    @Nullable List<String> allowedDomains, @Nullable Boolean localEmailVerification) {}
