package com.ratchetrelay.ui.dto.user;

/** {@code PUT /api/session/email} output: the address waiting for its link. */
public record PendingEmailResponse(String pendingEmail) {}
