package com.ratchetrelay.ui.dto.unlock;

import tools.jackson.databind.JsonNode;

/** WebAuthn options for the browser ({@code navigator.credentials.create/get}, JSON form). */
public record PasskeyOptionsResponse(JsonNode publicKey) {}
