package com.ratchetrelay.ui.dto.unlock;

import tools.jackson.databind.JsonNode;

/** A new passkey, pending, and the options of its PRF ceremony. */
public record PasskeyRegisteredResponse(long id, JsonNode publicKey) {}
