package com.ratchetrelay.ui.dto.auth;

import com.ratchetrelay.ui.model.auth.LoginMethodCheck;

/** A login method's test result: OIDC reads the discovery document again. */
public record LoginMethodTestResponse(boolean ok, String problem, String authorizationEndpoint) {

    /**
     * @param check the result
     * @return the view
     */
    public static LoginMethodTestResponse of(LoginMethodCheck check) {
        return new LoginMethodTestResponse(
                check.isOk(),
                check.problem().orElse(null),
                check.provider().map(o -> o.authorizationEndpoint().toString()).orElse(null));
    }
}
