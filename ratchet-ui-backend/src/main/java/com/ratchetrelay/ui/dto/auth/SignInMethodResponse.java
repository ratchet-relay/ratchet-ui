package com.ratchetrelay.ui.dto.auth;

import org.jspecify.annotations.Nullable;

/**
 * A method; {@code signInUrl} is where the browser goes (null for local accounts); {@code logo} the
 * logo its button shows ({@code github}, {@code google}, {@code oidc}), null for local accounts and
 * passkeys.
 */
public record SignInMethodResponse(
    String slug, String kind, @Nullable String logo, String name, @Nullable String signInUrl) {}
