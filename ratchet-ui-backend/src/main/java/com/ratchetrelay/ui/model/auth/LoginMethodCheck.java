package com.ratchetrelay.ui.model.auth;

import java.util.Optional;

/** What testing a login method found. */
public final class LoginMethodCheck {

    private final String problem;
    private final OidcProvider provider;

    private LoginMethodCheck(String problem, OidcProvider provider) {
        this.problem = problem;
        this.provider = provider;
    }

    /**
     * @param provider what an OIDC provider's document says, or null for other kinds
     * @return a check that passed
     */
    public static LoginMethodCheck ok(OidcProvider provider) {
        return new LoginMethodCheck(null, provider);
    }

    /**
     * @param problem what is wrong
     * @return a check that failed
     */
    public static LoginMethodCheck failed(String problem) {
        return new LoginMethodCheck(problem, null);
    }

    /**
     * @return true when it passed
     */
    public boolean isOk() {
        return problem == null;
    }

    /**
     * @return what is wrong
     */
    public Optional<String> problem() {
        return Optional.ofNullable(problem);
    }

    /**
     * @return the OIDC provider, for OIDC methods that passed
     */
    public Optional<OidcProvider> provider() {
        return Optional.ofNullable(provider);
    }
}
