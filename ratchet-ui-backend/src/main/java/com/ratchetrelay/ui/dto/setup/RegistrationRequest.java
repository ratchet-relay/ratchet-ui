package com.ratchetrelay.ui.dto.setup;

import java.util.List;

/** Step 6 input: {@code mode} open or approval; {@code allowedDomains}, empty for any. */
public record RegistrationRequest(String mode, List<String> allowedDomains) {}
