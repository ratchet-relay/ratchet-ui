package com.ratchetrelay.ui.dto.auth;

/** A method; {@code signInUrl} is where the browser goes (null for local accounts). */
public record SignInMethodResponse(String slug, String kind, String name, String signInUrl) {}
