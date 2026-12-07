package com.ratchetrelay.ui.dto.auth;

import org.jspecify.annotations.Nullable;

/** A method; {@code signInUrl} is where the browser goes (null for local accounts). */
public record SignInMethodResponse(
    String slug, String kind, String name, @Nullable String signInUrl) {}
