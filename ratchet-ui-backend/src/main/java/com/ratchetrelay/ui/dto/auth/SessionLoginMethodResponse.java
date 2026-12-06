package com.ratchetrelay.ui.dto.auth;

/** A login method the user signs in with; {@code kind} is null for a method deleted since. */
public record SessionLoginMethodResponse(String slug, String kind, String name) {}
