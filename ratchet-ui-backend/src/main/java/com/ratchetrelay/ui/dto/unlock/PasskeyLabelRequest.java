package com.ratchetrelay.ui.dto.unlock;

/**
 * {@code POST /api/session/passkeys/options} and {@code PATCH /api/session/passkeys/{id}} input.
 */
public record PasskeyLabelRequest(String label) {}
