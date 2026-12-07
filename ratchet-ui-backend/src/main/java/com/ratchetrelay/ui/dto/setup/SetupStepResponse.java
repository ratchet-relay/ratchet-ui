package com.ratchetrelay.ui.dto.setup;

/** One step: its id, its place in this install's order (1 for the first), its state. */
public record SetupStepResponse(String id, int position, String state) {}
