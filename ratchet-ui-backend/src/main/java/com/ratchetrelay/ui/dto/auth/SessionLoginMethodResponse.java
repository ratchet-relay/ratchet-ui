package com.ratchetrelay.ui.dto.auth;

import org.jspecify.annotations.Nullable;

/** A login method the user signs in with; {@code kind} is null for a method deleted since. */
public record SessionLoginMethodResponse(String slug, @Nullable String kind, String name) {}
