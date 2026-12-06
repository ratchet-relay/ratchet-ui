package com.ratchetrelay.ui.dto.setting;

import java.util.List;

/** The allowed domains; {@code preset}: set by a property. */
public record AllowedDomainsResponse(List<String> allowedDomains, boolean preset) {}
