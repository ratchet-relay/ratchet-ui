package com.ratchetrelay.ui.dto.setup;

/** Step 3 input: {@code kind} sqlite (nothing else) or postgresql (url, username, password). */
public record DatabaseRequest(String kind, String url, String username, String password) {}
