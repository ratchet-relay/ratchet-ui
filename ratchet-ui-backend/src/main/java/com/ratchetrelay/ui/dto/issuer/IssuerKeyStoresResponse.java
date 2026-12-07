package com.ratchetrelay.ui.dto.issuer;

import java.util.List;

/**
 * Where a new issuer key may be kept on this UI.
 *
 * @param keyStores {@code database}, and {@code pkcs11} when a token is configured
 */
public record IssuerKeyStoresResponse(List<String> keyStores) {}
