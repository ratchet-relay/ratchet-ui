package com.ratchetrelay.ui.dto.setup;

/**
 * Step 4 input: {@code keyStored} true confirms a copy of the master key is kept outside this
 * server.
 */
public record MasterKeyRequest(Boolean keyStored) {}
