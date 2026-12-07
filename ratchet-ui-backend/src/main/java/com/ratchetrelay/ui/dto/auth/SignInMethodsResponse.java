package com.ratchetrelay.ui.dto.auth;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The sign-in page's methods. {@code registration}: open or approval, null before the wizard's
 * registration step. {@code passwordReset}: local accounts can reset their password by mail. {@code
 * emailRequired}: a local account must give an e-mail address (mail is on). {@code passkeySignIn}:
 * passkeys sign in (U3a).
 */
public record SignInMethodsResponse(
    List<SignInMethodResponse> methods,
    boolean localSignIn,
    boolean localRegistration,
    @Nullable String registration,
    boolean passwordReset,
    boolean emailRequired,
    boolean passkeySignIn) {}
