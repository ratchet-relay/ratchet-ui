package com.ratchetrelay.ui.dto.setup;

import org.jspecify.annotations.Nullable;

/**
 * The TLS step's HTTPS choice: the variables holding the certificate (then its chain) and its key,
 * each PEM or {@code file:/path}; {@code port}, left out for the one served now.
 */
public record TlsVariablesRequest(
    String certificateVariable, String keyVariable, @Nullable Integer port) {}
