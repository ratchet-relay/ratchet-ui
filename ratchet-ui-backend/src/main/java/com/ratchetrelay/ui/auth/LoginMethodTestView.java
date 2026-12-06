package com.ratchetrelay.ui.auth;

/** A login method's test result: OIDC reads the discovery document again. */
public record LoginMethodTestView(boolean ok, String problem, String authorizationEndpoint) {

    /**
     * @param check the result
     * @return the view
     */
    public static LoginMethodTestView of(LoginMethodCheck check) {
        return new LoginMethodTestView(
                check.isOk(),
                check.problem().orElse(null),
                check.provider().map(o -> o.authorizationEndpoint().toString()).orElse(null));
    }
}
