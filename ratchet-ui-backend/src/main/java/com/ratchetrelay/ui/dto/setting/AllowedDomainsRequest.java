package com.ratchetrelay.ui.dto.setting;

import java.util.List;

/** {@code PUT /api/admin/domains} input. */
public record AllowedDomainsRequest(List<String> allowedDomains) {}
