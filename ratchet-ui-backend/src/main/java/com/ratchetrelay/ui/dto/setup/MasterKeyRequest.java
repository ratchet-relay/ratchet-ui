package com.ratchetrelay.ui.dto.setup;

/**
 * The master key step, confirming: {@code keyStored} true confirms a copy of the master key is kept
 * outside this server.
 */
public record MasterKeyRequest(Boolean keyStored) {}
